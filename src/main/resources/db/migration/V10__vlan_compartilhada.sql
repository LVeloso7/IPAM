-- Uma sub-rede pode referenciar uma VLAN de outro domínio
-- (ex.: VLAN de trânsito compartilhada). A VLAN continua pertencendo
-- a um único domínio; só a obrigação de ser o MESMO domínio da sub-rede sai.
ALTER TABLE sub_rede DROP CONSTRAINT fk_subrede_vlan_dominio;

-- Sem a FK composta, a integridade simples precisa continuar garantida:
-- não pode existir sub-rede apontando para VLAN inexistente,
-- nem é possível excluir VLAN em uso (sem ON DELETE).
ALTER TABLE sub_rede
  ADD CONSTRAINT fk_subrede_vlan FOREIGN KEY (vlan_id) REFERENCES vlan (id);