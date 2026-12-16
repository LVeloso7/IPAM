-- Origem do cadastro do IP: MANUAL (uma pessoa) ou DESCOBERTO (coleta do FortiAnalyzer).
-- Um IP descoberto conta na ocupação; quando alguém o edita, passa a MANUAL e fica permanente.
ALTER TABLE endereco_ip
    ADD COLUMN origem VARCHAR(20) NOT NULL DEFAULT 'MANUAL'
        CONSTRAINT ck_ip_origem CHECK (origem IN ('MANUAL', 'DESCOBERTO'));

-- Busca rápida dos descobertos (expiração e pendência), sem varrer os manuais.
CREATE INDEX ix_ip_descoberto ON endereco_ip (endereco) WHERE origem = 'DESCOBERTO';

-- Cada coleta passa a registrar quantos IPs cadastrou e quantos expirou.
ALTER TABLE coleta_atividade
    ADD COLUMN ips_descobertos INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN ips_expirados   INTEGER NOT NULL DEFAULT 0;
