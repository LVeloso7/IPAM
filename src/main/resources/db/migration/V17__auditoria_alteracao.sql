-- Histórico de alterações de cadastros (hoje: nome e descrição dos domínios).
-- Só cresce: a trigger recusa UPDATE e DELETE, como na auditoria de exclusões.
CREATE TABLE auditoria_alteracao (
    id              BIGSERIAL    PRIMARY KEY,
    ocorrido_em     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    autor           VARCHAR(255) NOT NULL,
    tipo            VARCHAR(20)  NOT NULL CHECK (tipo IN ('DOMINIO')),
    -- Sem chave estrangeira: o histórico continua depois que o item é excluído.
    item_id         BIGINT       NOT NULL,
    identificacao   VARCHAR(255) NOT NULL,
    campo           VARCHAR(50)  NOT NULL,
    valor_anterior  TEXT,
    valor_novo      TEXT
);
CREATE INDEX ix_auditoria_alteracao_ocorrido ON auditoria_alteracao (ocorrido_em DESC, id DESC);
CREATE INDEX ix_auditoria_alteracao_item ON auditoria_alteracao (tipo, item_id);

CREATE FUNCTION tg_auditoria_alteracao_imutavel() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'O histórico de alterações não pode ser alterado nem apagado';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER tg_auditoria_alteracao_imutavel
    BEFORE UPDATE OR DELETE ON auditoria_alteracao
    FOR EACH ROW EXECUTE FUNCTION tg_auditoria_alteracao_imutavel();