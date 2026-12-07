package com.projeto.ipam.usuario;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.projeto.ipam.TesteIntegracao;
import com.projeto.ipam.comum.ConflitoException;
import com.projeto.ipam.seguranca.Perfil;

class GestaoUsuariosTest extends TesteIntegracao {

    private static final String MOTIVO = "Ajuste de acesso para teste";

    @Test
    void primeiroAcessoRegistraComoLeituraEAudita() {
        assertThat(usuarioService.perfilVigente("Novato")).contains(Perfil.LEITURA);

        RegistroAuditoriaResponse registro = usuarioService.listarAuditoria().get(0);
        assertThat(registro.acao()).isEqualTo(AcaoAuditoria.REGISTRO);
        assertThat(registro.usuarioAlvo()).isEqualTo("novato");
        assertThat(registro.autor()).isEqualTo("sistema");
    }

    @Test
    void administradorInicialEPromovidoQuandoNaoHaNenhum() {
        assertThat(usuarioService.perfilVigente("teste")).contains(Perfil.ADMINISTRACAO);
        assertThat(usuarioService.listarAuditoria().get(0).acao()).isEqualTo(AcaoAuditoria.PROMOCAO_INICIAL);
    }

    @Test
    void administradorInicialNaoEPromovidoSeJaExisteOutro() {
        usuario("ana", Perfil.ADMINISTRACAO);
        assertThat(usuarioService.perfilVigente("teste")).contains(Perfil.LEITURA);
    }

    @Test
    void naoAlteraOProprioPerfil() {
        Long ana = usuario("ana", Perfil.ADMINISTRACAO);
        usuario("bruno", Perfil.ADMINISTRACAO);

        assertThatThrownBy(() -> usuarioService.alterarPerfil(ana, Perfil.LEITURA, MOTIVO, "ana"))
                .isInstanceOf(ConflitoException.class)
                .hasMessageContaining("próprio");
        assertThatThrownBy(() -> usuarioService.desativar(ana, MOTIVO, "ANA"))
                .isInstanceOf(ConflitoException.class);
    }

    @Test
    void naoRebaixaNemDesativaOUltimoAdministrador() {
        Long ana = usuario("ana", Perfil.ADMINISTRACAO);
        Long bruno = usuario("bruno", Perfil.ADMINISTRACAO);

        usuarioService.alterarPerfil(bruno, Perfil.OPERACAO, MOTIVO, "ana");

        // Bruno não é mais administrador, mas um administrador desativado também não conta.
        assertThatThrownBy(() -> usuarioService.alterarPerfil(ana, Perfil.LEITURA, MOTIVO, "carla"))
                .isInstanceOf(ConflitoException.class)
                .hasMessageContaining("único administrador");
        assertThatThrownBy(() -> usuarioService.desativar(ana, MOTIVO, "carla"))
                .isInstanceOf(ConflitoException.class);
    }

    @Test
    void registraCadaAlteracaoComAutorValoresEMotivo() {
        usuario("ana", Perfil.ADMINISTRACAO);
        Long bruno = usuario("bruno", Perfil.LEITURA);

        usuarioService.alterarPerfil(bruno, Perfil.OPERACAO, "Assumiu a operação da rede", "Ana");

        RegistroAuditoriaResponse registro = usuarioService.listarAuditoria().get(0);
        assertThat(registro.acao()).isEqualTo(AcaoAuditoria.ALTERACAO_PERFIL);
        assertThat(registro.autor()).isEqualTo("ana");
        assertThat(registro.usuarioAlvo()).isEqualTo("bruno");
        assertThat(registro.valorAnterior()).isEqualTo("LEITURA");
        assertThat(registro.valorNovo()).isEqualTo("OPERACAO");
        assertThat(registro.motivo()).isEqualTo("Assumiu a operação da rede");
    }

    @Test
    void auditoriaNaoPodeSerAlteradaNemApagada() {
        usuarioService.perfilVigente("novato");

        assertThatThrownBy(() -> jdbc.update("UPDATE auditoria_acesso SET autor = 'outro'"))
                .hasMessageContaining("não pode ser alterada");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM auditoria_acesso"))
                .hasMessageContaining("não pode ser alterada");
    }

    @Test
    void rebaixamentosSimultaneosNuncaDeixamOSistemaSemAdministrador() throws Exception {
        Long ana = usuario("ana", Perfil.ADMINISTRACAO);
        Long bruno = usuario("bruno", Perfil.ADMINISTRACAO);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch largada = new CountDownLatch(1);

        Callable<Boolean> anaRebaixaBruno = () -> {
            largada.await();
            try {
                usuarioService.alterarPerfil(bruno, Perfil.LEITURA, MOTIVO, "ana");
                return true;
            } catch (ConflitoException e) {
                return false;
            }
        };
        Callable<Boolean> brunoRebaixaAna = () -> {
            largada.await();
            try {
                usuarioService.alterarPerfil(ana, Perfil.LEITURA, MOTIVO, "bruno");
                return true;
            } catch (ConflitoException e) {
                return false;
            }
        };

        List<Future<Boolean>> resultados = List.of(executor.submit(anaRebaixaBruno), executor.submit(brunoRebaixaAna));
        largada.countDown();

        long sucessos = 0;
        for (Future<Boolean> resultado : resultados) {
            if (resultado.get()) sucessos++;
        }
        executor.shutdown();

        assertThat(sucessos).isEqualTo(1);
        assertThat(usuarioRepository.existsByPerfilAndAtivoTrue(Perfil.ADMINISTRACAO)).isTrue();
    }

    @Test
    void alteracaoDePerfilValeNaProximaRequisicao() throws Exception {
        usuario("ana", Perfil.ADMINISTRACAO);
        Long bruno = usuario("bruno", Perfil.LEITURA);
        String novoDominio = """
                {"nome": "Domínio do Bruno"}
                """;

        mvc.perform(post("/api/dominios").with(user("bruno")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(novoDominio))
                .andExpect(status().isForbidden());

        usuarioService.alterarPerfil(bruno, Perfil.ADMINISTRACAO, MOTIVO, "ana");

        mvc.perform(post("/api/dominios").with(user("bruno")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(novoDominio))
                .andExpect(status().isCreated());
    }

    @Test
    void usuarioDesativadoPerdeOAcessoNaHora() throws Exception {
        usuario("ana", Perfil.ADMINISTRACAO);
        Long bruno = usuario("bruno", Perfil.OPERACAO);

        mvc.perform(get("/api/vrfs").with(user("bruno"))).andExpect(status().isOk());

        usuarioService.desativar(bruno, "Mudou de área", "ana");

        mvc.perform(get("/api/vrfs").with(user("bruno")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.codigo").value("DESATIVADO"));
    }
}