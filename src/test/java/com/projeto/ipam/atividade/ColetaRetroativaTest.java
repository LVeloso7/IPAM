package com.projeto.ipam.atividade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import com.projeto.ipam.TesteIntegracao;
import com.projeto.ipam.seguranca.Perfil;

@Import(ColetaRetroativaTest.FortiAnalyzerFalso.class)
class ColetaRetroativaTest extends TesteIntegracao {

    @TestConfiguration
    static class FortiAnalyzerFalso {
        @Bean
        ColetorAtividade coletorAtividade(AtividadeRepository atividades, RegistroColetaRepository coletas) {
            ConsultaTopSources falso = (faixa, inicio, fim) ->
                    List.of(new LinhaTopSources("10.0.1.5", null, null, "FG100FTK00000001", "port5", 3L));
            return new ColetorAtividade(falso, atividades, coletas, new ParametrosColeta(
                    List.of(FaixaIpv4.de("10.0.0.0/8")), 1000, 50, 1, Duration.ZERO,
                    20, Duration.ofHours(2), Duration.ofMinutes(1)));
        }
    }

    @BeforeEach
    void cenario() {
        usuario("admin", Perfil.ADMINISTRACAO);
        usuario("operador", Perfil.OPERACAO);
        subRede(vrf("Global"), dominio("A"), "10.0.1.0/24");
    }

    // A retroativa roda em outra thread: espera todas as janelas terminarem.
    private void aguardarJanelas(int esperadas) throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            Long concluidas = jdbc.queryForObject("""
                    SELECT count(*) FROM coleta_atividade
                     WHERE origem = 'RETROATIVA' AND situacao <> 'EM_ANDAMENTO'
                    """, Long.class);
            if (concluidas == esperadas) {
                return;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("As janelas retroativas não terminaram a tempo");
    }

    @Test
    void coletaUmaJanelaPorDiaERegistraQuemPediu() throws Exception {
        mvc.perform(post("/api/coletas/retroativa").param("dias", "3").with(user("admin")).with(csrf()))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.dias").value(3));
        aguardarJanelas(3);

        List<java.util.Map<String, Object>> janelas = jdbc.queryForList("""
                SELECT situacao, solicitada_por, janela_fim - janela_inicio AS duracao
                  FROM coleta_atividade WHERE origem = 'RETROATIVA' ORDER BY janela_inicio
                """);
        assertThat(janelas).hasSize(3).allSatisfy(j -> {
            assertThat(j.get("situacao")).isEqualTo("CONCLUIDA");
            assertThat(j.get("solicitada_por")).isEqualTo("admin");
        });

        // O IP visto em todas as janelas tem o primeiro visto no início da mais antiga.
        OffsetDateTime primeiro = jdbc.queryForObject(
                "SELECT primeiro_visto FROM atividade_ip WHERE endereco = '10.0.1.5'", OffsetDateTime.class);
        assertThat(primeiro.toInstant()).isBefore(Instant.now().minus(Duration.ofDays(2)));
        // E entrou como descoberto.
        assertThat(jdbc.queryForObject(
                "SELECT origem FROM endereco_ip WHERE endereco = '10.0.1.5'", String.class)).isEqualTo("DESCOBERTO");
    }

    @Test
    void diasForaDoLimiteRecebem400() throws Exception {
        mvc.perform(post("/api/coletas/retroativa").param("dias", "0").with(user("admin")).with(csrf()))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/coletas/retroativa").param("dias", "31").with(user("admin")).with(csrf()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void somenteAdministracaoIniciaARetroativa() throws Exception {
        mvc.perform(post("/api/coletas/retroativa").param("dias", "1").with(user("operador")).with(csrf()))
                .andExpect(status().isForbidden());
    }
}