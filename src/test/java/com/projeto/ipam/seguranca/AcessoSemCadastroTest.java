package com.projeto.ipam.seguranca;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.projeto.ipam.TesteIntegracao;

@TestPropertySource(properties = "IPAM_ADMIN_INICIAL=chefe")
class AcessoSemCadastroTest extends TesteIntegracao {

    @Autowired
    private MockMvc mvc;

    private long cadastrados(String login) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM usuario WHERE login = ?", Long.class, login);
    }

    @Test
    void usuarioSemCadastroEhRecusadoENaoEhRegistrado() throws Exception {
        usuario("admin", Perfil.ADMINISTRACAO);

        mvc.perform(get("/api/painel/qualidade").with(user("estranho")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.codigo").value("DESATIVADO"));
        assertThat(cadastrados("estranho")).isZero();
    }

    @Test
    void usuarioDesativadoEhRecusado() throws Exception {
        usuario("admin", Perfil.ADMINISTRACAO);
        usuario("antigo", Perfil.OPERACAO);
        jdbc.update("UPDATE usuario SET ativo = false WHERE login = 'antigo'");

        mvc.perform(get("/api/painel/qualidade").with(user("antigo")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void administradorInicialEntraQuandoNaoHaNenhumAdministrador() throws Exception {
        mvc.perform(get("/api/painel/qualidade").with(user("chefe")))
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT perfil FROM usuario WHERE login = 'chefe'", String.class))
                .isEqualTo("ADMINISTRACAO");
    }

    @Test
    void administradorInicialNaoEntraSeJaExisteAdministrador() throws Exception {
        usuario("admin", Perfil.ADMINISTRACAO);

        mvc.perform(get("/api/painel/qualidade").with(user("chefe")))
                .andExpect(status().isUnauthorized());
        assertThat(cadastrados("chefe")).isZero();
    }
}