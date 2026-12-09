\set ON_ERROR_STOP on
SET search_path = analise;

-- ---------------------------------------------------------------
-- Visões tipadas sobre os dados brutos
-- ---------------------------------------------------------------

CREATE OR REPLACE VIEW subrede AS
SELECT id,
       dado->>'secao' AS secao,
       dado->>'cidr' AS texto,
       cidr_ou_nulo(dado->>'cidr') AS rede,
       dado->>'descricao' AS descricao,
       NULLIF(dado->>'vlan', 'NA') AS vlan,
       dado->>'dominioVlan' AS dominio_vlan,
       dado->>'mestre' AS mestre,
       coalesce(dado->>'cidr', '') LIKE '%(folder)' AS pasta
FROM bruto_subredes;

CREATE OR REPLACE VIEW ip AS
SELECT id,
       dado->>'secao' AS secao,
       dado->>'ip' AS texto,
       ip_ou_nulo(dado->>'ip') AS endereco,
       cidr_ou_nulo(dado->>'subrede') AS subrede,
       lower(dado->>'hostname') AS hostname,
       dado->>'mac' AS mac_texto,
       mac_ou_nulo(dado->>'mac') AS mac,
       dado->>'tag' AS tag,
       coalesce(dado->>'gateway' = 'Sim', false) AS gateway,
       dado->>'dono' AS dono,
       dado->>'descricao' AS descricao,
       dado->>'notas' AS notas
FROM bruto_ips;

CREATE OR REPLACE VIEW vlan AS
SELECT id,
       dado->>'dominio' AS dominio,
       dado->>'numero' AS numero,
       dado->>'nome' AS nome,
       dado->>'descricao' AS descricao
FROM bruto_vlans;

-- ---------------------------------------------------------------
-- Achados: sub-redes
-- ---------------------------------------------------------------

CREATE OR REPLACE VIEW achado_cidr_invalido AS
SELECT id, secao, texto FROM subrede WHERE NOT pasta AND rede IS NULL;

CREATE OR REPLACE VIEW achado_subrede_repetida AS
SELECT rede, count(*) AS vezes, string_agg(secao, ' | ' ORDER BY secao) AS secoes
FROM subrede WHERE rede IS NOT NULL
GROUP BY rede HAVING count(*) > 1;

CREATE OR REPLACE VIEW achado_sobreposicao_entre_secoes AS
SELECT a.secao AS secao_a, a.rede AS rede_a, b.secao AS secao_b, b.rede AS rede_b
FROM subrede a
JOIN subrede b ON a.id < b.id AND a.secao <> b.secao AND a.rede && b.rede;

CREATE OR REPLACE VIEW resumo_sobreposicao_por_secoes AS
SELECT least(secao_a, secao_b) AS secao_1, greatest(secao_a, secao_b) AS secao_2, count(*) AS sobreposicoes
FROM achado_sobreposicao_entre_secoes
GROUP BY 1, 2 ORDER BY 3 DESC;

-- ---------------------------------------------------------------
-- Achados: endereços IP
-- ---------------------------------------------------------------

CREATE OR REPLACE VIEW achado_ip_invalido AS
SELECT id, secao, texto FROM ip WHERE endereco IS NULL;

CREATE OR REPLACE VIEW achado_ip_sem_subrede_cadastrada AS
SELECT i.id, i.secao, i.texto, i.subrede FROM ip i
WHERE i.endereco IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM subrede s WHERE s.secao = i.secao AND s.rede = i.subrede);

CREATE OR REPLACE VIEW achado_ip_fora_da_subrede AS
SELECT id, secao, texto, subrede FROM ip
WHERE endereco IS NOT NULL AND subrede IS NOT NULL AND NOT endereco <<= subrede;

CREATE OR REPLACE VIEW achado_ip_rede_ou_broadcast AS
SELECT id, secao, texto, subrede FROM ip
WHERE family(endereco) = 4 AND masklen(subrede) <= 30
  AND host(endereco) IN (host(network(subrede)), host(broadcast(subrede)));

CREATE OR REPLACE VIEW achado_ip_repetido_na_secao AS
SELECT secao, endereco, count(*) AS vezes FROM ip
WHERE endereco IS NOT NULL
GROUP BY secao, endereco HAVING count(*) > 1;

CREATE OR REPLACE VIEW achado_ip_em_varias_secoes AS
SELECT endereco, string_agg(DISTINCT secao, ' | ') AS secoes FROM ip
WHERE endereco IS NOT NULL
GROUP BY endereco HAVING count(DISTINCT secao) > 1;

CREATE OR REPLACE VIEW achado_gateway_multiplo AS
SELECT secao, subrede, count(*) AS gateways FROM ip
WHERE gateway
GROUP BY secao, subrede HAVING count(*) > 1;

CREATE OR REPLACE VIEW achado_hostname_invalido AS
SELECT id, secao, texto, hostname FROM ip
WHERE hostname IS NOT NULL
  AND (length(hostname) > 253
       OR hostname !~ '^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?(\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)*$');

CREATE OR REPLACE VIEW achado_hostname_repetido AS
SELECT hostname, count(*) AS vezes, string_agg(texto, ', ' ORDER BY endereco) AS enderecos FROM ip
WHERE hostname IS NOT NULL
GROUP BY hostname HAVING count(*) > 1;

CREATE OR REPLACE VIEW achado_mac_invalido AS
SELECT id, secao, texto, mac_texto FROM ip WHERE mac_texto IS NOT NULL AND mac IS NULL;

CREATE OR REPLACE VIEW achado_campo_longo AS
SELECT id, secao, texto, 'responsável' AS campo, length(dono) AS tamanho FROM ip WHERE length(dono) > 100
UNION ALL
SELECT id, secao, texto, 'descrição + notas', length(coalesce(descricao, '') || coalesce(notas, ''))
FROM ip WHERE length(coalesce(descricao, '') || coalesce(notas, '')) > 1990;

-- ---------------------------------------------------------------
-- Achados: VLANs
-- ---------------------------------------------------------------

CREATE OR REPLACE VIEW achado_vlan_numero_invalido AS
SELECT id, dominio, numero, nome FROM vlan
WHERE CASE WHEN numero ~ '^[0-9]{1,4}$' THEN numero::int NOT BETWEEN 1 AND 4094 ELSE true END;

CREATE OR REPLACE VIEW achado_vlan_repetida_no_dominio AS
SELECT dominio, numero, count(*) AS vezes, string_agg(nome, ' | ') AS nomes FROM vlan
GROUP BY dominio, numero HAVING count(*) > 1;

CREATE OR REPLACE VIEW achado_vlan_nao_encontrada AS
SELECT s.id, s.secao, s.texto, s.vlan, s.dominio_vlan FROM subrede s
WHERE s.vlan IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM vlan v WHERE v.dominio = s.dominio_vlan AND v.numero = s.vlan);

CREATE OR REPLACE VIEW mapa_secao_dominio_vlan AS
SELECT secao, coalesce(dominio_vlan, '(sem VLAN)') AS dominio_vlan, count(*) AS subredes
FROM subrede WHERE NOT pasta
GROUP BY 1, 2 ORDER BY 1, 2;

-- ---------------------------------------------------------------
-- Resumo (só contagens e nomes de seções: pode ser compartilhado)
-- ---------------------------------------------------------------

\echo
\echo '== Totais =='
SELECT (SELECT count(*) FROM subrede WHERE NOT pasta) AS subredes,
       (SELECT count(*) FROM subrede WHERE pasta) AS pastas,
       (SELECT count(*) FROM ip) AS ips,
       (SELECT count(*) FROM vlan) AS vlans;

\echo '== Achados =='
SELECT 'Sub-redes com CIDR inválido' AS verificacao, count(*) AS quantidade FROM achado_cidr_invalido
UNION ALL SELECT 'Sub-redes repetidas (mesmo CIDR)', count(*) FROM achado_subrede_repetida
UNION ALL SELECT 'Sobreposições entre seções', count(*) FROM achado_sobreposicao_entre_secoes
UNION ALL SELECT 'IPs inválidos', count(*) FROM achado_ip_invalido
UNION ALL SELECT 'IPs sem sub-rede cadastrada', count(*) FROM achado_ip_sem_subrede_cadastrada
UNION ALL SELECT 'IPs fora da própria sub-rede', count(*) FROM achado_ip_fora_da_subrede
UNION ALL SELECT 'IPs que são rede ou broadcast', count(*) FROM achado_ip_rede_ou_broadcast
UNION ALL SELECT 'IPs repetidos na mesma seção', count(*) FROM achado_ip_repetido_na_secao
UNION ALL SELECT 'IPs presentes em várias seções', count(*) FROM achado_ip_em_varias_secoes
UNION ALL SELECT 'Sub-redes com mais de um gateway', count(*) FROM achado_gateway_multiplo
UNION ALL SELECT 'Hostnames fora do padrão', count(*) FROM achado_hostname_invalido
UNION ALL SELECT 'Hostnames repetidos', count(*) FROM achado_hostname_repetido
UNION ALL SELECT 'MACs inválidos', count(*) FROM achado_mac_invalido
UNION ALL SELECT 'Campos acima do limite', count(*) FROM achado_campo_longo
UNION ALL SELECT 'VLANs com número inválido', count(*) FROM achado_vlan_numero_invalido
UNION ALL SELECT 'VLANs repetidas no mesmo domínio', count(*) FROM achado_vlan_repetida_no_dominio
UNION ALL SELECT 'Sub-redes com VLAN não encontrada', count(*) FROM achado_vlan_nao_encontrada;

\echo '== Sobreposições por par de seções =='
SELECT * FROM resumo_sobreposicao_por_secoes;

\echo '== Seções x domínios de VLAN do phpIPAM =='
SELECT * FROM mapa_secao_dominio_vlan;
