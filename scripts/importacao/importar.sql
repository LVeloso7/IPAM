-- =====================================================================
-- Importação do phpIPAM para o novo IPAM
--
-- Simulação (padrão, desfaz tudo no fim):
--   docker exec -i ipam-db psql -U ipam -d ipam < importar.sql
-- Gravação:
--   docker exec -i ipam-db psql -U ipam -d ipam -v confirmar=1 < importar.sql
--
-- Pré-requisitos: schema importacao carregado com os JSONs e as tabelas
-- vrf/dominio/vlan/sub_rede/endereco_ip vazias (limpar-dados.sql).
-- =====================================================================
\set ON_ERROR_STOP on
BEGIN;

-- ---------------------------------------------------------------------
-- 1. AJUSTE AQUI: domínio L2 do phpIPAM -> domínio (seção) do novo IPAM.
--    Só é preciso para os domínios L2 cujo nome é diferente da seção.
--    Rode a simulação primeiro e veja a seção "Destino dos domínios L2".
-- ---------------------------------------------------------------------
CREATE TEMP TABLE mapa_l2 (l2 text PRIMARY KEY, dominio text NOT NULL);
-- INSERT INTO mapa_l2 VALUES
--   ('COMERCIAL', 'Nome exato da seção da Comercial'),
--   ('INDUSTRIA MATRIZ', 'Nome exato da seção da Indústria');

-- ---------------------------------------------------------------------
-- 2. Funções auxiliares (temporárias: somem ao fim da sessão)
-- ---------------------------------------------------------------------
-- Mesma regra do Java: espaços nas pontas removidos, texto vazio vira NULL.
CREATE FUNCTION pg_temp.texto(t text) RETURNS text LANGUAGE sql IMMUTABLE
AS $$ SELECT NULLIF(btrim(t), '') $$;

CREATE FUNCTION pg_temp.cidr_ou_nulo(t text) RETURNS cidr LANGUAGE plpgsql IMMUTABLE AS $$
BEGIN
  RETURN btrim(t)::cidr;
EXCEPTION WHEN others THEN
  RETURN NULL;
END $$;

-- Aceita só endereço de host (sem máscara ou com /32, /128).
-- Sem CASE dentro do IF: no PL/pgSQL o primeiro THEN encerra a condição.
CREATE FUNCTION pg_temp.ip_ou_nulo(t text) RETURNS inet LANGUAGE plpgsql IMMUTABLE AS $$
DECLARE v inet;
BEGIN
  v := btrim(t)::inet;
  IF (family(v) = 4 AND masklen(v) <> 32) OR (family(v) = 6 AND masklen(v) <> 128) THEN
    RETURN NULL;
  END IF;
  RETURN v;
EXCEPTION WHEN others THEN
  RETURN NULL;
END $$;

-- ---------------------------------------------------------------------
-- 3. Guarda: só importa num banco sem dados de endereçamento
-- ---------------------------------------------------------------------
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM vrf) OR EXISTS (SELECT 1 FROM dominio)
     OR EXISTS (SELECT 1 FROM vlan) OR EXISTS (SELECT 1 FROM sub_rede)
     OR EXISTS (SELECT 1 FROM endereco_ip) THEN
    RAISE EXCEPTION 'O banco já tem VRFs, domínios, VLANs, sub-redes ou IPs. Rode limpar-dados.sql antes.';
  END IF;
END $$;

-- ---------------------------------------------------------------------
-- 4. Dados de origem já convertidos
-- ---------------------------------------------------------------------
CREATE TEMP TABLE t_subrede AS
SELECT b.id AS origem,
       pg_temp.texto(b.dado->>'secao')                              AS secao,
       pg_temp.cidr_ou_nulo(b.dado->>'cidr')                        AS cidr,
       pg_temp.texto(b.dado->>'descricao')                          AS descricao,
       pg_temp.texto(b.dado->>'dominioVlan')                        AS vlan_l2,
       substring(btrim(b.dado->>'vlan') FROM '^\d+$')::int          AS vlan_numero,
       -- "Sub-rede mestre" que não é CIDR nem "/" é uma pasta: vira a Unidade.
       CASE WHEN pg_temp.cidr_ou_nulo(b.dado->>'mestre') IS NULL
            THEN pg_temp.texto(ltrim(btrim(b.dado->>'mestre'), '/')) END AS unidade
FROM importacao.bruto_subredes b;

-- A própria pasta aparece na exportação, mas não é uma sub-rede.
DELETE FROM t_subrede WHERE cidr IS NULL;

CREATE TEMP TABLE t_vlan AS
SELECT b.id AS origem,
       pg_temp.texto(b.dado->>'dominio')   AS l2,
       btrim(b.dado->>'numero')::int       AS numero,
       pg_temp.texto(b.dado->>'nome')      AS nome,
       pg_temp.texto(b.dado->>'descricao') AS descricao
FROM importacao.bruto_vlans b;

CREATE TEMP TABLE t_ip AS
SELECT b.id AS origem,
       pg_temp.ip_ou_nulo(b.dado->>'ip')                     AS endereco,
       pg_temp.texto(b.dado->>'hostname')                    AS hostname,
       pg_temp.texto(b.dado->>'descricao')                   AS descricao,
       pg_temp.texto(b.dado->>'notas')                       AS notas,
       pg_temp.texto(b.dado->>'dono')                        AS dono,
       pg_temp.texto(b.dado->>'mac')::macaddr                AS mac,
       pg_temp.texto(b.dado->>'tag')                         AS tag,
       COALESCE(pg_temp.texto(b.dado->>'gateway') = 'Sim', false) AS gateway
FROM importacao.bruto_ips b;

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM t_ip WHERE endereco IS NULL) THEN
    RAISE EXCEPTION 'Há IPs inválidos na origem (% linhas).',
      (SELECT count(*) FROM t_ip WHERE endereco IS NULL);
  END IF;
END $$;

-- Hostname válido: RFC 1123 + sublinhado (nomes NetBIOS/Windows).
-- Inválido não se perde: vai para a descrição.
ALTER TABLE t_ip ADD COLUMN hostname_valido boolean;
UPDATE t_ip SET hostname_valido = hostname IS NULL OR (
  length(hostname) <= 253 AND
  hostname ~* '^[a-z0-9_]([a-z0-9_-]{0,61}[a-z0-9_])?(\.[a-z0-9_]([a-z0-9_-]{0,61}[a-z0-9_])?)*$');

-- ---------------------------------------------------------------------
-- 5. Destino de cada domínio L2: mapa manual > seção de mesmo nome > novo
-- ---------------------------------------------------------------------
CREATE TEMP TABLE t_l2_destino AS
SELECT l.l2,
       COALESCE(m.dominio, s.secao, l.l2) AS dominio,
       CASE WHEN m.dominio IS NOT NULL THEN 'mapa manual'
            WHEN s.secao IS NOT NULL   THEN 'seção de mesmo nome'
            ELSE 'domínio novo (sem sub-redes)' END AS regra
FROM (SELECT DISTINCT l2 FROM t_vlan WHERE lower(l2) <> 'default') l
LEFT JOIN mapa_l2 m ON lower(m.l2) = lower(l.l2)
LEFT JOIN (SELECT DISTINCT secao FROM t_subrede) s ON lower(s.secao) = lower(l.l2);

-- ---------------------------------------------------------------------
-- 6. VRF e domínios
-- ---------------------------------------------------------------------
INSERT INTO vrf (nome, descricao)
VALUES ('Global', 'Espaço de endereçamento único da empresa (importado do phpIPAM).');

INSERT INTO dominio (nome, descricao)
SELECT DISTINCT ON (lower(nome)) nome, 'Importado do phpIPAM.'
FROM (SELECT secao AS nome, 0 AS prioridade FROM t_subrede
      UNION ALL
      SELECT dominio, 1 FROM t_l2_destino) x
ORDER BY lower(nome), prioridade;

-- ---------------------------------------------------------------------
-- 7. VLANs
--    - VLAN de domínio L2 real -> domínio de destino desse L2
--    - VLAN do "default" -> copiada para cada domínio cujas sub-redes a usam
--    - Mesmo número no mesmo domínio -> um registro só; fica o nome do L2
--      real (prioridade 0) ou o mais antigo; os demais nomes vão p/ descrição
-- ---------------------------------------------------------------------
CREATE TEMP TABLE t_vlan_destino AS
SELECT v.origem, d.dominio, v.numero, v.nome, v.descricao, 0 AS prioridade
FROM t_vlan v
JOIN t_l2_destino d ON d.l2 = v.l2
UNION ALL
SELECT DISTINCT v.origem, s.secao, v.numero, v.nome, v.descricao, 1
FROM t_vlan v
JOIN t_subrede s ON lower(s.vlan_l2) = 'default' AND s.vlan_numero = v.numero
WHERE lower(v.l2) = 'default';

CREATE TEMP TABLE t_vlan_final AS
WITH ordenadas AS (
  SELECT lower(dominio) AS chave, numero, nome, descricao, origem,
         row_number() OVER (PARTITION BY lower(dominio), numero
                            ORDER BY prioridade, origem) AS ordem
  FROM t_vlan_destino
)
SELECT p.chave, p.numero,
       COALESCE(p.nome, 'VLAN ' || p.numero) AS nome,
       NULLIF(concat_ws(E'\n',
         (SELECT string_agg(DISTINCT o.descricao, ' | ')
            FROM ordenadas o WHERE o.chave = p.chave AND o.numero = p.numero),
         'Também registrada no phpIPAM como: ' ||
         (SELECT string_agg(DISTINCT o.nome, ', ')
            FROM ordenadas o
           WHERE o.chave = p.chave AND o.numero = p.numero
             AND lower(o.nome) <> lower(COALESCE(p.nome, '')))
       ), '') AS descricao,
       (SELECT count(*) FROM ordenadas o
         WHERE o.chave = p.chave AND o.numero = p.numero) AS registros_de_origem
FROM ordenadas p
WHERE p.ordem = 1;

INSERT INTO vlan (dominio_id, numero, nome, descricao)
SELECT d.id, f.numero, f.nome, f.descricao
FROM t_vlan_final f
JOIN dominio d ON lower(d.nome) = f.chave;

-- ---------------------------------------------------------------------
-- 8. Sub-redes (com a VLAN resolvida), depois a hierarquia
-- ---------------------------------------------------------------------
CREATE TEMP TABLE t_subrede_resolvida AS
SELECT s.*, d.id AS dominio_id, v.id AS vlan_id
FROM t_subrede s
JOIN dominio d ON lower(d.nome) = lower(s.secao)
LEFT JOIN dominio dv
       ON s.vlan_numero IS NOT NULL
      AND lower(dv.nome) = lower(CASE WHEN lower(s.vlan_l2) = 'default' THEN s.secao
                                      ELSE (SELECT t.dominio FROM t_l2_destino t WHERE t.l2 = s.vlan_l2) END)
LEFT JOIN vlan v ON v.dominio_id = dv.id AND v.numero = s.vlan_numero;

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM t_subrede_resolvida WHERE vlan_numero IS NOT NULL AND vlan_id IS NULL) THEN
    RAISE EXCEPTION 'Há % sub-redes com VLAN que não foi encontrada no destino.',
      (SELECT count(*) FROM t_subrede_resolvida WHERE vlan_numero IS NOT NULL AND vlan_id IS NULL);
  END IF;
END $$;

INSERT INTO sub_rede (vrf_id, dominio_id, cidr, vlan_id, unidade, descricao, criado_por)
SELECT (SELECT id FROM vrf WHERE nome = 'Global'),
       s.dominio_id, s.cidr, s.vlan_id, s.unidade, s.descricao, 'importacao-phpipam'
FROM t_subrede_resolvida s
ORDER BY s.origem;

-- Pai = menor bloco da mesma VRF que contém a sub-rede (mesma regra do Java).
UPDATE sub_rede s
SET pai_id = (SELECT p.id FROM sub_rede p
              WHERE p.vrf_id = s.vrf_id AND p.cidr >> s.cidr
              ORDER BY masklen(p.cidr) DESC
              LIMIT 1);

-- ---------------------------------------------------------------------
-- 9. IPs, cada um na sub-rede mais específica que o contém
-- ---------------------------------------------------------------------
INSERT INTO endereco_ip (vrf_id, sub_rede_id, endereco, hostname, mac, status,
                         descricao, gateway, responsavel, criado_por)
SELECT g.id, sr.id, i.endereco,
       CASE WHEN i.hostname_valido THEN i.hostname END,
       i.mac,
       CASE WHEN i.tag = 'Reserved' THEN 'RESERVADO' ELSE 'EM_USO' END,
       NULLIF(concat_ws(E'\n',
         i.descricao,
         'Notas: ' || i.notas,
         CASE WHEN NOT i.hostname_valido THEN 'Identificação no phpIPAM: ' || i.hostname END
       ), ''),
       i.gateway, i.dono, 'importacao-phpipam'
FROM t_ip i
CROSS JOIN (SELECT id FROM vrf WHERE nome = 'Global') g
CROSS JOIN LATERAL (SELECT s.id FROM sub_rede s
                    WHERE s.vrf_id = g.id AND s.cidr >>= i.endereco
                    ORDER BY masklen(s.cidr) DESC
                    LIMIT 1) sr
ORDER BY i.origem;

-- ---------------------------------------------------------------------
-- 10. Conferência: qualquer diferença aborta a transação inteira
-- ---------------------------------------------------------------------
DO $$
DECLARE
  esperado bigint; gravado bigint;
BEGIN
  SELECT count(*) INTO esperado FROM t_subrede;
  SELECT count(*) INTO gravado FROM sub_rede;
  IF esperado <> gravado THEN
    RAISE EXCEPTION 'Sub-redes: esperado %, gravado %', esperado, gravado;
  END IF;

  SELECT count(*) INTO esperado FROM t_ip;
  SELECT count(*) INTO gravado FROM endereco_ip;
  IF esperado <> gravado THEN
    RAISE EXCEPTION 'IPs: esperado %, gravado % (IP sem sub-rede?)', esperado, gravado;
  END IF;

  SELECT count(*) INTO esperado FROM t_vlan_final;
  SELECT count(*) INTO gravado FROM vlan;
  IF esperado <> gravado THEN
    RAISE EXCEPTION 'VLANs: esperado %, gravado %', esperado, gravado;
  END IF;
END $$;

-- ---------------------------------------------------------------------
-- 11. Relatório
-- ---------------------------------------------------------------------
\echo
\echo '== Destino dos domínios L2 do phpIPAM'
SELECT l2 AS dominio_l2, dominio AS destino, regra FROM t_l2_destino ORDER BY 1;

\echo '== Totais'
SELECT 'VRFs' AS item, count(*) AS quantidade FROM vrf
UNION ALL SELECT 'Domínios', count(*) FROM dominio
UNION ALL SELECT 'VLANs', count(*) FROM vlan
UNION ALL SELECT '  VLANs que juntaram registros repetidos', count(*) FROM t_vlan_final WHERE registros_de_origem > 1
UNION ALL SELECT '  VLANs do "default" sem uso (não importadas)', count(*)
            FROM t_vlan v WHERE lower(v.l2) = 'default'
             AND NOT EXISTS (SELECT 1 FROM t_vlan_destino d WHERE d.origem = v.origem)
UNION ALL SELECT 'Sub-redes', count(*) FROM sub_rede
UNION ALL SELECT '  com sub-rede pai', count(*) FROM sub_rede WHERE pai_id IS NOT NULL
UNION ALL SELECT '  com VLAN', count(*) FROM sub_rede WHERE vlan_id IS NOT NULL
UNION ALL SELECT '  com VLAN de outro domínio', count(*)
            FROM sub_rede s JOIN vlan v ON v.id = s.vlan_id WHERE v.dominio_id <> s.dominio_id
UNION ALL SELECT 'IPs', count(*) FROM endereco_ip
UNION ALL SELECT '  reservados', count(*) FROM endereco_ip WHERE status = 'RESERVADO'
UNION ALL SELECT '  gateways', count(*) FROM endereco_ip WHERE gateway
UNION ALL SELECT '  hostnames movidos para a descrição', count(*) FROM t_ip WHERE NOT hostname_valido
UNION ALL SELECT '  descrição acima de 2000 caracteres', count(*) FROM endereco_ip WHERE length(descricao) > 2000;

\echo '== Valores de VLAN não numéricos nas sub-redes (tratados como "sem VLAN")'
SELECT btrim(dado->>'vlan') AS valor, count(*) FROM importacao.bruto_subredes
WHERE btrim(dado->>'vlan') !~ '^\d+$' GROUP BY 1 ORDER BY 2 DESC;

\echo '== Unidades'
SELECT COALESCE(unidade, '(nenhuma)') AS unidade, count(*) FROM sub_rede GROUP BY 1 ORDER BY 2 DESC;

\echo '== VLANs repetidas que foram juntadas com nomes diferentes'
SELECT d.nome AS dominio, f.numero, f.nome AS nome_mantido, f.descricao
FROM t_vlan_final f JOIN dominio d ON lower(d.nome) = f.chave
WHERE f.descricao LIKE '%Também registrada no phpIPAM como:%'
ORDER BY 1, 2;

-- ---------------------------------------------------------------------
-- 12. Gravar ou desfazer
-- ---------------------------------------------------------------------
\if :{?confirmar}
  COMMIT;
  \echo '>>> IMPORTAÇÃO GRAVADA.'
\else
  ROLLBACK;
  \echo '>>> SIMULAÇÃO: nada foi gravado. Para gravar, rode com -v confirmar=1.'
\endif