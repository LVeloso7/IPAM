package com.projeto.ipam.atividade;

import com.projeto.ipam.seguranca.Perfil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.projeto.ipam.TesteIntegracao;

@Import(ColetaSobDemandaTest.FortiAnalyzerFalso.class)
class ColetaSobDemandaTest extends TesteIntegracao {

    @TestConfiguration
    static class FortiAnalyzerFalso {
        @Bean
        ColetorAtividade coletorAtividade(AtividadeRepository atividades, RegistroColetaRepository coletas) {
            ConsultaTopSources falso = (faixa, inicio, fim) -> List
                    .of(new LinhaTopSources("10.0.1.5", null, null, "FG100FTK00000001", "port5", 7L));
            return new ColetorAtividade(falso, atividades, coletas, new ParametrosColeta(
                    List.of(FaixaIpv4.de("10.0.0.0/8")), 1000, 50, 1, Duration.ZERO,
                    20, Duration.ofHours(2), Duration.ofMinutes(1)));
        }
    }

    @Autowired
    private MockMvc mvc;

    private long subRede;

    @BeforeEach
    void rede() {
        usuario("admin", Perfil.ADMINISTRACAO);
        usuario("leitor", Perfil.LEITURA);
        var vrf = vrf("Global");
        var dominio = dominio("A");
        subRede(vrf, dominio, "10.0.1.0/24");
        subRede(vrf, dominio, "fd00:1::/64");
        subRede = jdbc.queryForObject("SELECT id FROM sub_rede WHERE cidr = '10.0.1.0/24'", Long.class);
    }

    private MockHttpServletRequestBuilder atualizar(long id) {
        return post("/api/sub-redes/{id}/atividade/atualizar", id).with(user("admin"))
                .with(csrf());
    }

    // A coleta roda em outra thread: espera ela sair de EM_ANDAMENTO.
    private Map<String, Object> aguardarColeta() throws InterruptedException {
        for (int i = 0; i < 50; i++) {
            Map<String, Object> c = jdbc.queryForMap(
                    "SELECT id, situacao, faixa::text AS faixa, solicitada_por FROM coleta_atividade ORDER BY id DESC LIMIT 1");
            if (!"EM_ANDAMENTO".equals(c.get("situacao"))) {
                return c;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("A coleta não terminou a tempo");
    }

    @Test
    void atualizaASubRedeERegistraQuemPediu() throws Exception {
        mvc.perform(atualizar(subRede))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.origem").value("SOB_DEMANDA"))
                .andExpect(jsonPath("$.solicitadaPor").doesNotExist());

        Map<String, Object> c = aguardarColeta();
        assertThat(c.get("situacao")).isEqualTo("CONCLUIDA");
        assertThat(c.get("faixa")).isEqualTo("10.0.1.0/24");
        assertThat(c.get("solicitada_por")).isEqualTo("admin");
        assertThat(jdbc.queryForObject("SELECT sessoes FROM atividade_ip WHERE endereco = '10.0.1.5'", Long.class))
                .isEqualTo(7);
    }

    @Test
    void segundoPedidoDentroDoIntervaloRecebe429() throws Exception {
        mvc.perform(atualizar(subRede)).andExpect(status().isAccepted());
        aguardarColeta();

        mvc.perform(atualizar(subRede)).andExpect(status().isTooManyRequests());
    }

    @Test
    void subRedeIpv6Recebe400() throws Exception {
        long ipv6 = jdbc.queryForObject("SELECT id FROM sub_rede WHERE cidr = 'fd00:1::/64'", Long.class);

        mvc.perform(atualizar(ipv6)).andExpect(status().isBadRequest());
    }

    @Test
    void acompanhamentoNaoExpoeDetalhesMasAAdministracaoVe() throws Exception {
        mvc.perform(atualizar(subRede)).andExpect(status().isAccepted());
        long id = ((Number) aguardarColeta().get("id")).longValue();

        mvc.perform(get("/api/coletas/{id}", id).with(user("admin")))
                .andExpect(jsonPath("$.situacao").value("CONCLUIDA"))
                .andExpect(jsonPath("$.ipsRegistrados").value(1))
                .andExpect(jsonPath("$.solicitadaPor").doesNotExist());

        mvc.perform(get("/api/coletas").with(user("admin")))
                .andExpect(jsonPath("$[0].solicitadaPor").value("admin"));
    }

    @Test
    void perfilDeLeituraTambemPodeAtualizar() throws Exception {
        mvc.perform(post("/api/sub-redes/{id}/atividade/atualizar", subRede)
                .with(user("leitor")).with(csrf()))
                .andExpect(status().isAccepted());
        aguardarColeta();
    }
}