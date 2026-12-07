CREATE TABLE usuario (
    id            BIGSERIAL    PRIMARY KEY,
    login         VARCHAR(255) NOT NULL UNIQUE CHECK (login = LOWER(login)),
    perfil        VARCHAR(20)  NOT NULL CHECK (perfil IN ('LEITURA', 'OPERACAO', 'ADMINISTRACAO')),
    ativo         BOOLEAN      NOT NULL DEFAULT true,
    criado_em     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    ultimo_acesso TIMESTAMPTZ
);

CREATE TABLE auditoria_acesso (
    id             BIGSERIAL    PRIMARY KEY,
    ocorrido_em    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    autor          VARCHAR(255) NOT NULL,
    usuario_alvo   VARCHAR(255) NOT NULL,
    acao           VARCHAR(30)  NOT NULL
        CHECK (acao IN ('REGISTRO', 'PROMOCAO_INICIAL', 'ALTERACAO_PERFIL', 'DESATIVACAO', 'REATIVACAO')),
    valor_anterior VARCHAR(30),
    valor_novo     VARCHAR(30),
    motivo         TEXT
);
CREATE INDEX ix_auditoria_acesso_data ON auditoria_acesso (ocorrido_em DESC);

-- A auditoria só aceita inclusões.
CREATE FUNCTION auditoria_somente_inclusao() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'A auditoria de acessos não pode ser alterada nem excluída';
END;
$$;

CREATE TRIGGER tg_auditoria_acesso_imutavel
    BEFORE UPDATE OR DELETE ON auditoria_acesso
    FOR EACH ROW EXECUTE FUNCTION auditoria_somente_inclusao();