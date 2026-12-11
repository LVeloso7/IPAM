package com.projeto.ipam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;

import com.projeto.ipam.seguranca.Perfil;
import com.projeto.ipam.subrede.SubRedeResponse;

class ExclusaoTest extends TesteIntegracao {

    private Long vrf;

    @BeforeEach
    void preparar() {
        usuario("admin", Perfil.ADMINISTRACAO);
        usuario("operador", Perfil.OPERACAO);
        vrf = vrf("Global");
    }

    private Long vlan(Long dominioId, int numero, String nome) {
        return jdbc.queryForObject(
                "INSERT INTO vlan (dominio_id, numero, nome) VALUES (?, ?, ?) RETURNING id",
                Long.class, dominioId, numero, nome);
    }

    private long registrosDeAuditoria() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM auditoria_exclusao", Long.class);
    }

    @Test
    void subRedeComIpsNaoEhExcluidaENadaEhRegistrado() throws Exception {
        Long a = dominio("A");
        SubRedeResponse s = subRede(vrf, a, "10.1.0.0/24");
        ip(vrf, "10.1.0.10");

        mvc.perform(get("/api/sub-redes/{id}/exclusao", s.id()).with(user("admin")))
                .andExpect(jsonPath("$.ips").value(1))
                .andExpect(jsonPath("$.podeExcluir").value(false));

        mvc.perform(delete("/api/sub-redes/{id}", s.id()).with(user("admin")).with(csrf()))
                .andExpect(status().isConflict());
        assertThat(registrosDeAuditoria()).isZero();
    }

    @Test
    void exclusaoDeSubRedePromoveFilhasERegistraFotografia() throws Exception {
        Long a = dominio("A");
        SubRedeResponse mae = subRede(vrf, a, "10.0.0.0/16");
        SubRedeResponse filha = subRede(vrf, a, "10.0.1.0/24");

        mvc.perform(delete("/api/sub-redes/{id}", mae.id()).with(user("admin")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motivo\": \"Bloco desativado\"}"))
                .andExpect(status().isNoContent());

        Long paiDaFilha = jdbc.queryForObject("SELECT pai_id FROM sub_rede WHERE id = ?", Long.class, filha.id());
        assertThat(paiDaFilha).isNull();

        mvc.perform(get("/api/auditoria/exclusoes").with(user("admin")))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].tipo").value("SUB_REDE"))
                .andExpect(jsonPath("$[0].identificacao").value("10.0.0.0/16"))
                .andExpect(jsonPath("$[0].autor").value("admin"))
                .andExpect(jsonPath("$[0].motivo").value("Bloco desativado"))
                .andExpect(jsonPath("$[0].detalhes").value(org.hamcrest.Matchers.containsString("Domínio: A")));
    }

    @Test
    void dominioSemSubRedesEhExcluidoJuntoComAsVlans() throws Exception {
        Long a = dominio("A");
        vlan(a, 10, "USUARIOS");
        vlan(a, 20, "SERVIDORES");

        mvc.perform(get("/api/dominios/{id}/exclusao", a).with(user("admin")))
                .andExpect(jsonPath("$.vlans", hasSize(2)))
                .andExpect(jsonPath("$.podeExcluir").value(true));

        // Sem corpo: o motivo é opcional.
        mvc.perform(delete("/api/dominios/{id}", a).with(user("admin")).with(csrf()))
                .andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM vlan", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dominio", Long.class)).isZero();
        String detalhes = jdbc.queryForObject("SELECT detalhes FROM auditoria_exclusao", String.class);
        assertThat(detalhes).contains("10 (USUARIOS)", "20 (SERVIDORES)");
    }

    @Test
    void dominioComVlanUsadaPorOutroDominioNaoEhExcluido() throws Exception {
        Long a = dominio("A");
        Long b = dominio("B");
        Long vlanDeA = vlan(a, 110, "VPN_TRANSITO");
        subRedeService.criar(vrf, b, "10.5.0.0/30", vlanDeA, null, null, USUARIO);

        mvc.perform(get("/api/dominios/{id}/exclusao", a).with(user("admin")))
                .andExpect(jsonPath("$.podeExcluir").value(false))
                .andExpect(jsonPath("$.vlansEmUsoExterno[0]").value("110 (VPN_TRANSITO), usada por 10.5.0.0/30 em B"));

        mvc.perform(delete("/api/dominios/{id}", a).with(user("admin")).with(csrf()))
                .andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM vlan", Long.class)).isEqualTo(1);
        assertThat(registrosDeAuditoria()).isZero();
    }

    @Test
    void somenteAdministradorExcluiEConsultaOHistorico() throws Exception {
        Long a = dominio("A");
        SubRedeResponse s = subRede(vrf, a, "10.2.0.0/24");

        mvc.perform(delete("/api/sub-redes/{id}", s.id()).with(user("operador")).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/dominios/{id}", a).with(user("operador")).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/auditoria/exclusoes").with(user("operador")))
                .andExpect(status().isForbidden());
    }

    @Test
    void motivoLongoDemaisEhRecusado() throws Exception {
        Long a = dominio("A");
        mvc.perform(delete("/api/dominios/{id}", a).with(user("admin")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motivo\": \"" + "x".repeat(501) + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void historicoDeExclusoesNaoPodeSerAlteradoNemApagado() throws Exception {
        Long a = dominio("A");
        mvc.perform(delete("/api/dominios/{id}", a).with(user("admin")).with(csrf()))
                .andExpect(status().isNoContent());

        assertThatThrownBy(() -> jdbc.update("UPDATE auditoria_exclusao SET autor = 'outro'"))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM auditoria_exclusao"))
                .isInstanceOf(DataAccessException.class);
    }
}