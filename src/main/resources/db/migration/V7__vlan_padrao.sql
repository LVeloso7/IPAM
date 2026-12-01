CREATE TABLE vlan_padrao (
    id        BIGSERIAL    PRIMARY KEY,
    numero    INTEGER      NOT NULL UNIQUE CHECK (numero BETWEEN 1 AND 4094),
    nome      VARCHAR(100) NOT NULL,
    descricao TEXT
);