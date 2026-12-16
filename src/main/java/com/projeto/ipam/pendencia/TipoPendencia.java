package com.projeto.ipam.pendencia;

/*
Cada pendência guarda a condição SQL que a define. A contagem do painel e a lista
da página usam ESTA condição, então os números sempre batem.
As condições são constantes do código: nunca concatenar texto vindo do usuário aqui.
Apelidos: "s" = sub_rede, "i" = endereco_ip, "a" = atividade_ip.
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

    // Os descobertos ficam de fora: já aparecem na pendência própria deles.
    IPS_SEM_HOSTNAME(Alvo.IP, "i.hostname IS NULL AND i.origem = 'MANUAL'"),

    IPS_SEM_RESPONSAVEL(Alvo.IP, "i.responsavel IS NULL AND i.origem = 'MANUAL'"),

    IPS_PARA_REVISAR(Alvo.IP, "i.descricao LIKE '%Identificação no phpIPAM:%'"),

    // Cadastrados pela coleta e ainda não revisados por ninguém.
    IPS_DESCOBERTOS(Alvo.IP, "i.origem = 'DESCOBERTO'"),

    IPS_NUNCA_VISTOS(Alvo.IP, Trechos.IP_MONITORAVEL + " AND " + Trechos.HA_COLETA + """
             AND NOT EXISTS (SELECT 1 FROM atividade_ip a WHERE a.endereco = i.endereco)"""),

    IPS_SEM_ATIVIDADE(Alvo.IP, Trechos.IP_MONITORAVEL + " AND " + Trechos.HA_COLETA + """
             AND EXISTS (SELECT 1 FROM atividade_ip a
                         WHERE a.endereco = i.endereco AND a.ultimo_visto < now() - interval '30 days')""");

    // ATIVIDADE: IPs vistos no tráfego, sem cadastro. Nenhuma pendência usa hoje
    // (a coleta cadastra os vistos sozinha), mas a listagem continua pronta.
    public enum Alvo { SUB_REDE, IP, ATIVIDADE }

    /*
     * Trechos reaproveitados. Ficam numa classe aninhada porque as constantes
     * do enum são criadas antes dos campos estáticos do próprio enum.
     */
    private static final class Trechos {
        // Só o que a coleta procura: IPv4 nas faixas privadas (padrão de ipam.fortianalyzer.faixas).
        // Gateway (o próprio FortiGate) e reservado não geram tráfego de origem.
        static final String IP_MONITORAVEL = """
                family(i.endereco) = 4 AND NOT i.gateway AND i.status <> 'RESERVADO'
                AND (i.endereco << '10.0.0.0/8' OR i.endereco << '172.16.0.0/12'
                     OR i.endereco << '192.168.0.0/16')""";

        // Sem nenhuma coleta concluída, "nunca visto" não quer dizer nada.
        static final String HA_COLETA = """
                EXISTS (SELECT 1 FROM coleta_atividade c
                        WHERE c.origem = 'AGENDADA' AND c.situacao = 'CONCLUIDA')""";
    }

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
