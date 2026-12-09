\set ON_ERROR_STOP on

-- Tudo fica no schema "analise": nunca toca nas tabelas do IPAM.
DROP SCHEMA IF EXISTS analise CASCADE;
CREATE SCHEMA analise;
SET search_path = analise;

-- Os dados brutos exportados do phpIPAM, um registro JSON por linha.
CREATE TABLE bruto_subredes (id serial PRIMARY KEY, dado jsonb NOT NULL);
CREATE TABLE bruto_ips      (id serial PRIMARY KEY, dado jsonb NOT NULL);
CREATE TABLE bruto_vlans    (id serial PRIMARY KEY, dado jsonb NOT NULL);

-- Conversões que devolvem NULL em vez de erro, para os valores inválidos virarem achados.
CREATE FUNCTION cidr_ou_nulo(t text) RETURNS cidr LANGUAGE plpgsql IMMUTABLE AS $$
BEGIN
    RETURN t::cidr;
EXCEPTION WHEN others THEN
    RETURN NULL;
END $$;

CREATE FUNCTION ip_ou_nulo(t text) RETURNS inet LANGUAGE plpgsql IMMUTABLE AS $$
DECLARE
    v inet;
BEGIN
    v := t::inet;
    IF (family(v) = 4 AND masklen(v) <> 32) OR (family(v) = 6 AND masklen(v) <> 128) THEN
        RETURN NULL;
    END IF;
    RETURN v;
EXCEPTION WHEN others THEN
    RETURN NULL;
END $$;

CREATE FUNCTION mac_ou_nulo(t text) RETURNS macaddr LANGUAGE plpgsql IMMUTABLE AS $$
BEGIN
    RETURN t::macaddr;
EXCEPTION WHEN others THEN
    RETURN NULL;
END $$;
