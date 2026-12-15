package com.projeto.ipam.seguranca;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.projeto.ipam.TesteIntegracao;

class CsrfApiTest extends TesteIntegracao {

    private Long vrf;
    private String corpo;

    @BeforeEach
    void preparar() {
        vrf = vrf("Teste");
        corpo = """
                {"dominioId": %d, "cidr": "10.0.5.0/24"}
                """.formatted(dominio("Teste"));
        usuario("operador", Perfil.OPERACAO);
        usuario("leitor", Perfil.LEITURA);
    }

    @Test
    void alteracaoSemTokenERecusada() throws Exception {
        mvc.perform(post("/api/vrfs/{vrfId}/sub-redes", vrf).with(user("operador"))
                .contentType(MediaType.APPLICATION_JSON).content(corpo))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("CSRF"));
    }

    @Test
    void alteracaoComTokenEAceita() throws Exception {
        mvc.perform(post("/api/vrfs/{vrfId}/sub-redes", vrf).with(user("operador")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(corpo))
                .andExpect(status().isCreated());
    }

    // "teste" é o IPAM_ADMIN_INICIAL dos testes: como este teste não cria nenhum
    // administrador, ele entra pela chave de emergência.
    @Test
    void scriptComCredencialExplicitaNaoPrecisaDeToken() throws Exception {
        mvc.perform(post("/api/vrfs/{vrfId}/sub-redes", vrf)
                .with(httpBasic("teste", "senha-de-teste"))
                .contentType(MediaType.APPLICATION_JSON).content(corpo))
                .andExpect(status().isCreated());
    }

    @Test
    void endpointEntregaOTokenEONomeDoCabecalho() throws Exception {
        mvc.perform(get("/api/auth/csrf").with(user("leitor")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cabecalho").value("X-CSRF-TOKEN"))
                .andExpect(jsonPath("$.token").isNotEmpty());
    }
}