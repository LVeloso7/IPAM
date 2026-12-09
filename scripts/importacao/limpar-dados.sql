-- Remove VRFs, domínios, VLANs, sub-redes e IPs (dados de demonstração).
-- Preserva: usuario, auditoria_acesso e vlan_padrao.
-- Faça um backup com pg_dump antes.
\set ON_ERROR_STOP on
BEGIN;
TRUNCATE endereco_ip, sub_rede, vlan, dominio, vrf RESTART IDENTITY;
COMMIT;
\echo 'Dados de endereçamento removidos. Usuários, auditoria e catálogo de VLANs preservados.'