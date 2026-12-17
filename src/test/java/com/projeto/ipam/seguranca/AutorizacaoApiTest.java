package com.projeto.ipam.seguranca;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.projeto.ipam.TesteIntegracao;

class AutorizacaoApiTest extends TesteIntegracao {

    private Long vrf;
    private Long dominio;

    @BeforeEach
    void preparar() {
        vrf = vrf("Teste");
        dominio = dominio("Teste");
        usuario("admin", Perfil.ADMINISTRACAO);
        usuario("operador", Perfil.OPERACAO);
        usuario("leitor", Perfil.LEITURA);
    }

    private String novaSubRede(String cidr) {
        return """
                {"dominioId": %d, "cidr": "%s"}
                """.formatted(dominio, cidr);
    }

    @Test
    void leituraConsultaMasNaoAltera() throws Exception {
        mvc.perform(get("/api/vrfs").with(user("leitor"))).andExpect(status().isOk());

        mvc.perform(post("/api/vrfs/{vrfId}/sub-redes", vrf).with(user("leitor")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(novaSubRede("10.0.5.0/24")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("PERFIL"));
    }

    @Test
    void operacaoCadastraSubRedeMasNaoExclui() throws Exception {
        mvc.perform(post("/api/vrfs/{vrfId}/sub-redes", vrf).with(user("operador")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(novaSubRede("10.0.5.0/24")))
                .andExpect(status().isCreated());

        Long id = subRede(vrf, dominio, "10.0.6.0/24").id();
        mvc.perform(delete("/api/sub-redes/{id}", id).with(user("operador")).with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    void administracaoExcluiSubRede() throws Exception {
        Long id = subRede(vrf, dominio, "10.0.6.0/24").id();
        mvc.perform(delete("/api/sub-redes/{id}", id).with(user("admin")).with(csrf()))
                .andExpect(status().isNoContent());
    }

    @Test
    void operacaoNaoCriaDominioNemAlteraOCatalogo() throws Exception {
        mvc.perform(post("/api/dominios").with(user("operador")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"nome": "Novo domínio"}
                        """))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/vlans-padrao").with(user("operador"))).andExpect(status().isOk());

        mvc.perform(post("/api/vlans-padrao").with(user("operador")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"numero": 5, "nome": "TI"}
                        """))
                .andExpect(status().isForbidden());
    }

    @Test
    void somenteAdministracaoConsultaOsUsuarios() throws Exception {
        mvc.perform(get("/api/usuarios").with(user("operador"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/usuarios/auditoria").with(user("leitor"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/usuarios").with(user("admin"))).andExpect(status().isOk());
    }

    // Autenticado, mas sem cadastro no IPAM: não chega nem à sessão (a tela
    // inicial).
    @Test
    void primeiroAcessoSemCadastroEhRecusado() throws Exception {
        mvc.perform(get("/api/auth/sessao").with(user("novato")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.codigo").value("DESATIVADO"));
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM usuario WHERE login = 'novato'", Long.class)).isZero();
    }

    @Test
    void somenteAdministracaoRenomeiaDominio() throws Exception {
        String corpo = """
                {"nome": "Comercial Norte", "descricao": null}
                """;

        mvc.perform(put("/api/dominios/{id}", dominio).with(user("operador")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(corpo))
                .andExpect(status().isForbidden());

        mvc.perform(put("/api/dominios/{id}", dominio).with(user("admin")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(corpo))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nome").value("Comercial Norte"));
    }
}