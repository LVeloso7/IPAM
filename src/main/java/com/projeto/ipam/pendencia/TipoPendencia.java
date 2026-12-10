package com.projeto.ipam.pendencia;

/*  
Cada pendência guarda a condição SQL que a define. A contagem do painel e a lista
da página usam ESTA condição, então os números sempre batem.
As condições são constantes do código: nunca concatenar texto vindo do usuário aqui.
Apelidos: "s" = sub_rede, "i" = endereco_ip.
 */
public enum TipoPendencia {

    SUB_REDES_SEM_GATEWAY(Alvo.SUB_REDE, """
            ((family(s.cidr) = 4 AND masklen(s.cidr) < 30)
              OR (family(s.cidr) = 6 AND masklen(s.cidr) < 127))
            AND NOT EXISTS (SELECT 1 FROM endereco_ip g
                            WHERE g.sub_rede_id = s.id AND g.gateway)"""),

    SUB_REDES_SEM_VLAN(Alvo.SUB_REDE, "s.vlan_id IS NULL"),

    // Considera os IPs das filhas: um bloco que só contém sub-redes com IPs não está vazio.
    SUB_REDES_SEM_IPS(Alvo.SUB_REDE, """
            NOT EXISTS (SELECT 1 FROM endereco_ip x
                        JOIN sub_rede d ON d.id = x.sub_rede_id
                        WHERE d.vrf_id = s.vrf_id AND d.cidr <<= s.cidr)"""),

    IPS_SEM_HOSTNAME(Alvo.IP, "i.hostname IS NULL"),

    IPS_SEM_RESPONSAVEL(Alvo.IP, "i.responsavel IS NULL"),

    IPS_PARA_REVISAR(Alvo.IP, "i.descricao LIKE '%Identificação no phpIPAM:%'");

    public enum Alvo { SUB_REDE, IP }

    private final Alvo alvo;
    private final String condicao;

    TipoPendencia(Alvo alvo, String condicao) {
        this.alvo = alvo;
        this.condicao = condicao;
    }

    public Alvo alvo() {
        return alvo;
    }

    String condicao() {
        return condicao;
    }
}