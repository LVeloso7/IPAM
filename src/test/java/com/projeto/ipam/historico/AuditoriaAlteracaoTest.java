package com.projeto.ipam.historico;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.projeto.ipam.TesteIntegracao;
import com.projeto.ipam.dominio.DominioService;
import com.projeto.ipam.seguranca.Perfil;

class AuditoriaAlteracaoTest extends TesteIntegracao {

    @Autowired
    private DominioService dominios;

    @Autowired
    private AuditoriaAlteracaoService auditoria;

    private Long comercial;
    private String descricaoAtual;

    @BeforeEach
    void cenario() {
        usuario("admin", Perfil.ADMINISTRACAO);
        usuario("leitor", Perfil.LEITURA);
        comercial = dominio("Comercial");
        descricaoAtual = dominios.buscarPorId(comercial).getDescricao();
    }

    @Test
    void renomearRegistraONomeAntigoONovoEQuemAlterou() {
        dominios.atualizar(comercial, "Comercial Norte", descricaoAtual, "Ana");

        List<RegistroAlteracaoResponse> registros = auditoria.listar();
        assertThat(registros).singleElement().satisfies(r -> {
            assertThat(r.tipo()).isEqualTo("DOMINIO");
            assertThat(r.itemId()).isEqualTo(comercial);
            assertThat(r.campo()).isEqualTo("nome");
            assertThat(r.valorAnterior()).isEqualTo("Comercial");
            assertThat(r.valorNovo()).isEqualTo("Comercial Norte");
            assertThat(r.autor()).isEqualTo("ana");
        });
    }

    @Test
    void salvarSemMudarNadaNaoRegistra() {
        dominios.atualizar(comercial, "Comercial", descricaoAtual, "ana");

        assertThat(auditoria.listar()).isEmpty();
    }

    @Test
    void mudarADescricaoTambemFicaRegistrado() {
        dominios.atualizar(comercial, "Comercial", "Unidade de vendas", "ana");

        assertThat(auditoria.listar()).singleElement()
                .satisfies(r -> assertThat(r.campo()).isEqualTo("descricao"));
    }

    @Test
    void historicoNaoPodeSerAlteradoNemApagado() {
        dominios.atualizar(comercial, "Comercial Norte", descricaoAtual, "ana");

        assertThatThrownBy(() -> jdbc.update("UPDATE auditoria_alteracao SET autor = 'outro'"))
                .hasMessageContaining("não pode ser alterado");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM auditoria_alteracao"))
                .hasMessageContaining("não pode ser alterado");
    }

    @Test
    void somenteAdministracaoConsultaOHistorico() throws Exception {
        mvc.perform(get("/api/auditoria/alteracoes").with(user("leitor")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/auditoria/alteracoes").with(user("admin")))
                .andExpect(status().isOk());
    }
}