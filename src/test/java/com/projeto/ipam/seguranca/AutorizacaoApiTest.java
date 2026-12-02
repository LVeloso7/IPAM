package com.projeto.ipam.seguranca;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;

import com.projeto.ipam.TesteIntegracao;

class AutorizacaoApiTest extends TesteIntegracao {

    private Long vrf;
    private Long dominio;

    @BeforeEach
    void preparar() {
        vrf = vrf("Teste");
        dominio = dominio("Teste");
    }

    private String novaSubRede(String cidr) {
        return """
                {"dominioId": %d, "cidr": "%s"}
                """.formatted(dominio, cidr);
    }

    @Test
    @WithMockUser(roles = "LEITURA")
    void leituraConsultaMasNaoAltera() throws Exception {
        mvc.perform(get("/api/vrfs")).andExpect(status().isOk());

        mvc.perform(post("/api/vrfs/{vrfId}/sub-redes", vrf).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(novaSubRede("10.0.5.0/24")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("PERFIL"));
    }

    @Test
    @WithMockUser(roles = "OPERACAO")
    void operacaoCadastraSubRedeMasNaoExclui() throws Exception {
        mvc.perform(post("/api/vrfs/{vrfId}/sub-redes", vrf).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(novaSubRede("10.0.5.0/24")))
                .andExpect(status().isCreated());

        Long id = subRede(vrf, dominio, "10.0.6.0/24").id();
        mvc.perform(delete("/api/sub-redes/{id}", id).with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMINISTRACAO")
    void administracaoExcluiSubRede() throws Exception {
        Long id = subRede(vrf, dominio, "10.0.6.0/24").id();
        mvc.perform(delete("/api/sub-redes/{id}", id).with(csrf()))
                .andExpect(status().isNoContent());
    }

    @Test
    @WithMockUser(roles = "OPERACAO")
    void operacaoNaoCriaDominioNemAlteraOCatalogo() throws Exception {
        mvc.perform(post("/api/dominios").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"nome": "Novo domínio"}
                                """))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/vlans-padrao")).andExpect(status().isOk());

        mvc.perform(post("/api/vlans-padrao").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"numero": 5, "nome": "TI"}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMINISTRACAO")
    void administracaoTambemTemOsPerfisInferiores() throws Exception {
        mvc.perform(get("/api/vrfs")).andExpect(status().isOk());
        mvc.perform(post("/api/dominios").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"nome": "Novo domínio"}
                                """))
                .andExpect(status().isCreated());
    }

    @Test
    @WithMockUser(authorities = "ROLE_OUTRO_SISTEMA")
    void usuarioSemPerfilDoIpamNaoConsultaNada() throws Exception {
        mvc.perform(get("/api/vrfs")).andExpect(status().isForbidden());
    }
}