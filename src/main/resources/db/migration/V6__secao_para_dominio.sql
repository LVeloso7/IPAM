-- Tabela e colunas
ALTER TABLE secao RENAME TO dominio;
ALTER TABLE sub_rede RENAME COLUMN secao_id TO dominio_id;
ALTER TABLE vlan RENAME COLUMN secao_id TO dominio_id;

-- Sequência, chave primária e índices
ALTER SEQUENCE secao_id_seq RENAME TO dominio_id_seq;
ALTER TABLE dominio RENAME CONSTRAINT secao_pkey TO dominio_pkey;
ALTER INDEX uq_secao_nome_lower RENAME TO uq_dominio_nome_lower;
ALTER INDEX ix_subrede_secao RENAME TO ix_subrede_dominio;

-- Restrições
ALTER TABLE sub_rede RENAME CONSTRAINT sub_rede_secao_id_fkey TO sub_rede_dominio_id_fkey;
ALTER TABLE sub_rede RENAME CONSTRAINT fk_subrede_vlan_secao TO fk_subrede_vlan_dominio;
ALTER TABLE vlan RENAME CONSTRAINT vlan_secao_id_fkey TO vlan_dominio_id_fkey;
ALTER TABLE vlan RENAME CONSTRAINT uq_vlan_secao_numero TO uq_vlan_dominio_numero;
ALTER TABLE vlan RENAME CONSTRAINT uq_vlan_id_secao TO uq_vlan_id_dominio;