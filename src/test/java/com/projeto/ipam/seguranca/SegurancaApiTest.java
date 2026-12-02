package com.projeto.ipam.seguranca;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;

import com.projeto.ipam.TesteIntegracao;

class SegurancaApiTest extends TesteIntegracao {

    @Test
    void semAutenticacaoResponde401SemAbrirOPopUpDoNavegador() throws Exception {
        mvc.perform(get("/api/vrfs"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist("WWW-Authenticate"));
    }

    @Test
    void loginComSenhaErradaDevolveMensagemGenerica() throws Exception {
        mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"usuario": "teste", "senha": "errada"}
                        """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Usuário ou senha inválidos"));
    }

    @Test
    void usuarioInexistenteRecebeAMesmaMensagem() throws Exception {
        mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"usuario": "nao-existe", "senha": "qualquer"}
                        """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Usuário ou senha inválidos"));
    }

    @Test
    void loginCorretoDevolveOUsuario() throws Exception {
        mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"usuario": "teste", "senha": "senha-de-teste"}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usuario").value("teste"))
                .andExpect(jsonPath("$.usuario").value("teste"))
                .andExpect(jsonPath("$.perfil").value("ADMINISTRACAO"));
    }

    @Test
    @WithMockUser(username = "teste", roles = "OPERACAO")
    void cidrInvalidoDevolveProblemDetailComASugestaoCorreta() throws Exception {
        Long vrf = vrf("Teste");
        Long dominio = dominio("Teste");

        mvc.perform(post("/api/vrfs/{vrfId}/sub-redes", vrf)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"dominioId": %d, "cidr": "10.0.5.17/24"}
                        """.formatted(dominio)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value(containsString("10.0.5.0/24")));
    }

    @Test
    @WithMockUser(username = "teste", roles ="LEITURA")
    void rotaInexistenteTambemUsaProblemDetail() throws Exception {
        mvc.perform(get("/api/nao-existe"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }
}