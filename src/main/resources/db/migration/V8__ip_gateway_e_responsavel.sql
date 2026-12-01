ALTER TABLE endereco_ip
    ADD COLUMN gateway     BOOLEAN      NOT NULL DEFAULT false,
    ADD COLUMN responsavel VARCHAR(100);

-- No máximo um gateway por sub-rede.
CREATE UNIQUE INDEX uq_ip_gateway_por_subrede
    ON endereco_ip (sub_rede_id)
    WHERE gateway;