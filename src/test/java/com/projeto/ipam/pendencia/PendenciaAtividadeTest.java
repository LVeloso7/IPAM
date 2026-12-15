package com.projeto.ipam.pendencia;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.projeto.ipam.TesteIntegracao;

class PendenciaAtividadeTest extends TesteIntegracao {

    @Autowired
    private PendenciaService pendencias;

    private void ip(String endereco, String status, boolean gateway) {
        jdbc.update("""
                INSERT INTO endereco_ip (sub_rede_id, vrf_id, endereco, status, gateway, criado_por)
                SELECT s.id, s.vrf_id, CAST(? AS inet), ?, ?, 'teste'
                  FROM sub_rede s WHERE s.cidr >>= CAST(? AS inet)
                 ORDER BY masklen(s.cidr) DESC LIMIT 1
                """, endereco, status, gateway, endereco);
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
        subRede(vrf, dominio, "10.0.1.128/25");
        jdbc.update("""
                INSERT INTO coleta_atividade (origem, janela_inicio, janela_fim, situacao, concluida_em)
                VALUES ('AGENDADA', now() - interval '1 hour', now(), 'CONCLUIDA', now())
                """);

        ip("10.0.1.1", "EM_USO", true); // gateway nunca visto: ignorado
        ip("10.0.1.5", "EM_USO", false); // visto ontem: em dia
        ip("10.0.1.6", "EM_USO", false); // visto há 40 dias: sem atividade
        ip("10.0.1.7", "EM_USO", false); // nunca visto
        ip("10.0.1.8", "RESERVADO", false); // reservado nunca visto: ignorado
        visto("10.0.1.5", 1);
        visto("10.0.1.6", 40);

        visto("10.0.1.50", 2); // ativo sem cadastro
        visto("10.0.1.51", 45); // sem cadastro, mas inativo há 45 dias
        visto("10.0.1.200", 3); // ativo sem cadastro, na filha /25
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
    void ativosNaoCadastradosAparecemNaSubRedeMaisEspecifica() {
        PendenciasResponse r = pendencias.listar(TipoPendencia.IPS_ATIVOS_NAO_CADASTRADOS, null, 0);

        assertThat(r.total()).isEqualTo(2);
        assertThat(r.ativos())
                .extracting(AtivoNaoCadastradoResponse::endereco, AtivoNaoCadastradoResponse::subRedeCidr)
                .containsExactly(tuple("10.0.1.50", "10.0.1.0/24"), tuple("10.0.1.200", "10.0.1.128/25"));
    }
}