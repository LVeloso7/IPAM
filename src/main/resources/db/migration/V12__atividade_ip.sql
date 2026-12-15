-- Estado atual de cada IP visto no tráfego (FortiAnalyzer).
-- Só IPs dentro de sub-redes cadastradas; sem série histórica e sem usuários (minimização).
CREATE TABLE atividade_ip (
    endereco          INET         PRIMARY KEY,
    primeiro_visto    TIMESTAMPTZ  NOT NULL,
    ultimo_visto      TIMESTAMPTZ  NOT NULL,
    fortigates        TEXT[]       NOT NULL DEFAULT '{}',
    interface_origem  VARCHAR(100),
    -- Só um nome de verdade: quando o FortiGate não conhece o nome, ele repete o IP.
    hostname          VARCHAR(255),
    macs              MACADDR[]    NOT NULL DEFAULT '{}',
    tipos_dispositivo TEXT[]       NOT NULL DEFAULT '{}',
    -- Sessões na janela da última coleta: medida de atividade, não de volume total.
    sessoes           BIGINT       NOT NULL DEFAULT 0 CHECK (sessoes >= 0),
    atualizado_em     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_atividade_sem_mascara
        CHECK (masklen(endereco) = CASE family(endereco) WHEN 4 THEN 32 ELSE 128 END),
    CONSTRAINT ck_atividade_ordem CHECK (ultimo_visto >= primeiro_visto)
);
-- GiST: cruzar atividade com sub-redes (sub_rede.cidr >>= atividade_ip.endereco).
CREATE INDEX ix_atividade_endereco_gist ON atividade_ip USING gist (endereco inet_ops);
CREATE INDEX ix_atividade_ultimo_visto ON atividade_ip (ultimo_visto);

-- Registro de cada coleta: quando rodou, o que fez e se falhou.
CREATE TABLE coleta_atividade (
    id               BIGSERIAL    PRIMARY KEY,
    origem           VARCHAR(20)  NOT NULL CHECK (origem IN ('AGENDADA', 'SOB_DEMANDA')),
    solicitada_por   VARCHAR(255),          -- usuário, na coleta sob demanda
    faixa            CIDR,                  -- sob demanda: a sub-rede; agendada: null (todas)
    janela_inicio    TIMESTAMPTZ  NOT NULL,
    janela_fim       TIMESTAMPTZ  NOT NULL,
    iniciada_em      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    concluida_em     TIMESTAMPTZ,
    situacao         VARCHAR(20)  NOT NULL
        CHECK (situacao IN ('EM_ANDAMENTO', 'CONCLUIDA', 'FALHOU')),
    consultas        INTEGER      NOT NULL DEFAULT 0,
    ips_recebidos    INTEGER      NOT NULL DEFAULT 0,
    ips_registrados  INTEGER      NOT NULL DEFAULT 0,
    -- Mensagem para diagnóstico. Nunca guardar a chave da API nem a resposta bruta.
    erro             TEXT,
    CONSTRAINT ck_coleta_janela CHECK (janela_fim > janela_inicio)
);
CREATE INDEX ix_coleta_iniciada ON coleta_atividade (iniciada_em DESC);

-- No máximo uma coleta agendada em andamento: duas instâncias do IPAM
-- (ou um atraso) não podem coletar ao mesmo tempo.
CREATE UNIQUE INDEX uq_coleta_agendada_em_andamento
    ON coleta_atividade (origem)
    WHERE origem = 'AGENDADA' AND situacao = 'EM_ANDAMENTO';