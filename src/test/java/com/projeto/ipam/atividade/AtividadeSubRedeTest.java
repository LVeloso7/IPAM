package com.projeto.ipam.atividade;

import com.projeto.ipam.seguranca.Perfil;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import com.projeto.ipam.TesteIntegracao;

class AtividadeSubRedeTest extends TesteIntegracao {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private AtividadeRepository atividades;

    private long id(String cidr) {
        return jdbc.queryForObject("SELECT id FROM sub_rede WHERE cidr = CAST(? AS cidr)", Long.class, cidr);
    }

    private static AtividadeObservada visto(String ip) {
        return new AtividadeObservada(ip, List.of("FG100FTK00000001"), "port5", null, List.of(), List.of(), 3);
    }

    @BeforeEach
    void rede() {
        usuario("admin", Perfil.ADMINISTRACAO);
        var vrf = vrf("Global");
        var dominio = dominio("A");
        subRede(vrf, dominio, "10.0.1.0/24");
        subRede(vrf, dominio, "10.0.1.128/25");
        atividades.registrar(List.of(visto("10.0.1.5"), visto("10.0.1.200")),
                Instant.parse("2026-12-15T10:00:00Z"), Instant.parse("2026-12-15T11:00:00Z"));
    }

    @Test
    void cadaIpApareceNaSubRedeMaisEspecifica() throws Exception {
        mvc.perform(get("/api/sub-redes/{id}/atividade", id("10.0.1.0/24")).with(user("admin")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.coletaHabilitada").value(false))
                .andExpect(jsonPath("$.ips.length()").value(1))
                .andExpect(jsonPath("$.ips[0].endereco").value("10.0.1.5"))
                .andExpect(jsonPath("$.ips[0].sessoes").value(3));

        mvc.perform(get("/api/sub-redes/{id}/atividade", id("10.0.1.128/25")).with(user("admin")))
                .andExpect(jsonPath("$.ips.length()").value(1))
                .andExpect(jsonPath("$.ips[0].endereco").value("10.0.1.200"));
    }

    @Test
    void atualizarComColetaDesligadaRecebe503() throws Exception {
        mvc.perform(post("/api/sub-redes/{id}/atividade/atualizar", id("10.0.1.0/24"))
                .with(user("admin")).with(csrf()))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void subRedeInexistenteRecebe404() throws Exception {
        mvc.perform(get("/api/sub-redes/{id}/atividade", 999_999).with(user("admin")))
                .andExpect(status().isNotFound());
    }
}