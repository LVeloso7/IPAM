-- A "unidade" da sub-rede repetia o domínio: na importação, só 28 sub-redes do
-- Comercial a tinham, com o nome da pasta do phpIPAM ("ACOCEARENSE").
-- Backup feito antes (pg_dump); a informação, se necessária, vai na descrição do domínio.
ALTER TABLE sub_rede DROP COLUMN unidade;
