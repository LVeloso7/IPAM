package com.projeto.ipam.pendencia;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.projeto.ipam.TesteIntegracao;

class PendenciaAtividadeTest extends TesteIntegracao {

    @Autowired
    private PendenciaService pendencias;

    private void ip(String endereco, String status, boolean gateway, String origem) {
        jdbc.update("""
                INSERT INTO endereco_ip (sub_rede_id, vrf_id, endereco, status, gateway, origem, criado_por)
                SELECT s.id, s.vrf_id, CAST(? AS inet), ?, ?, ?, 'teste'
                  FROM sub_rede s WHERE s.cidr >>= CAST(? AS inet)
                 ORDER BY masklen(s.cidr) DESC LIMIT 1
                """, endereco, status, gateway, origem, endereco);
    }

    private void visto(String endereco, int diasAtras) {
        jdbc.update("""
                INSERT INTO atividade_ip (endereco, primeiro_visto, ultimo_visto)
                VALUES (CAST(? AS inet), now() - make_interval(days => ? + 1), now() - make_interval(days => ?))
                """, endereco, diasAtras, diasAtras);
    }

    @BeforeEach
    void cenario() {
        var vrf = vrf("Global");
        var dominio = dominio("A");
        subRede(vrf, dominio, "10.0.1.0/24");
        jdbc.update("""
                INSERT INTO coleta_atividade (origem, janela_inicio, janela_fim, situacao, concluida_em)
                VALUES ('AGENDADA', now() - interval '1 hour', now(), 'CONCLUIDA', now())
                """);

        ip("10.0.1.1", "EM_USO", true, "MANUAL");       // gateway nunca visto: ignorado
        ip("10.0.1.5", "EM_USO", false, "MANUAL");      // visto ontem: em dia
        ip("10.0.1.6", "EM_USO", false, "MANUAL");      // visto há 40 dias: sem atividade
        ip("10.0.1.7", "EM_USO", false, "MANUAL");      // nunca visto
        ip("10.0.1.8", "RESERVADO", false, "MANUAL");   // reservado nunca visto: ignorado
        ip("10.0.1.50", "EM_USO", false, "DESCOBERTO"); // cadastrado pela coleta
        visto("10.0.1.5", 1);
        visto("10.0.1.6", 40);
        visto("10.0.1.50", 2);
    }

    @Test
    void nuncaVistosIgnoramGatewayEReservado() {
        assertThat(pendencias.contar(TipoPendencia.IPS_NUNCA_VISTOS)).isEqualTo(1);
        assertThat(pendencias.listar(TipoPendencia.IPS_NUNCA_VISTOS, null, 0).ips())
                .extracting("endereco").containsExactly("10.0.1.7");
    }

    @Test
    void semAtividadeSaoOsVistosHaMaisDe30Dias() {
        assertThat(pendencias.contar(TipoPendencia.IPS_SEM_ATIVIDADE)).isEqualTo(1);
        assertThat(pendencias.listar(TipoPendencia.IPS_SEM_ATIVIDADE, null, 0).ips())
                .extracting("endereco").containsExactly("10.0.1.6");
    }

    @Test
    void semColetaConcluidaNaoHaPendenciaDeAtividade() {
        jdbc.update("DELETE FROM coleta_atividade");

        assertThat(pendencias.contar(TipoPendencia.IPS_NUNCA_VISTOS)).isZero();
        assertThat(pendencias.contar(TipoPendencia.IPS_SEM_ATIVIDADE)).isZero();
    }

    @Test
    void descobertosTemPendenciaPropriaEFicamForaDasDeCadastro() {
        assertThat(pendencias.listar(TipoPendencia.IPS_DESCOBERTOS, null, 0).ips())
                .extracting("endereco").containsExactly("10.0.1.50");
        // Os 5 manuais não têm hostname nem responsável; o descoberto não entra nessas contas.
        assertThat(pendencias.contar(TipoPendencia.IPS_SEM_HOSTNAME)).isEqualTo(5);
        assertThat(pendencias.contar(TipoPendencia.IPS_SEM_RESPONSAVEL)).isEqualTo(5);
    }
}
