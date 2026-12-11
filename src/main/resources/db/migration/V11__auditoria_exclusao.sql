CREATE TABLE auditoria_exclusao (
    id             BIGSERIAL    PRIMARY KEY,
    ocorrido_em    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    autor          VARCHAR(255) NOT NULL,
    tipo           VARCHAR(20)  NOT NULL CHECK (tipo IN ('DOMINIO', 'SUB_REDE')),
    -- Nome do domínio ou CIDR da sub-rede.
    identificacao  VARCHAR(255) NOT NULL,
    -- Fotografia do que foi apagado: depois da exclusão, só existe aqui.
    detalhes       TEXT,
    motivo         TEXT
);
CREATE INDEX ix_auditoria_exclusao_data ON auditoria_exclusao (ocorrido_em DESC);

CREATE FUNCTION auditoria_exclusao_somente_inclusao() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'A auditoria de exclusões não pode ser alterada nem excluída';
END;
$$;

CREATE TRIGGER tg_auditoria_exclusao_imutavel
    BEFORE UPDATE OR DELETE ON auditoria_exclusao
    FOR EACH ROW EXECUTE FUNCTION auditoria_exclusao_somente_inclusao();