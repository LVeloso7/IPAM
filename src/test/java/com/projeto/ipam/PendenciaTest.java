package com.projeto.ipam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.function.ToLongFunction;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.projeto.ipam.painel.PainelService;
import com.projeto.ipam.painel.QualidadeResponse;
import com.projeto.ipam.pendencia.PendenciaService;
import com.projeto.ipam.pendencia.TipoPendencia;
import com.projeto.ipam.seguranca.Perfil;

class PendenciaTest extends TesteIntegracao {

    @Autowired
    private PainelService painelService;
    @Autowired
    private PendenciaService pendenciaService;

    private Long vrf;
    private Long a;

    @BeforeEach
    void preparar() {
        usuario("leitor", Perfil.LEITURA);
        vrf = vrf("Global");
        a = dominio("A");
        Long b = dominio("B");
        subRede(vrf, a, "10.0.0.0/16"); // mãe: sem IPs diretos, mas a filha tem
        subRede(vrf, a, "10.0.1.0/24"); // filha com IPs e gateway
        subRede(vrf, a, "10.0.2.0/24"); // vazia
        subRede(vrf, b, "10.9.0.0/30"); // link: fica fora de "sem gateway"
        ip(vrf, "10.0.1.1");
        ip(vrf, "10.0.1.2");
        jdbc.update("""
                UPDATE endereco_ip SET gateway = true, hostname = 'gw01', responsavel = 'Redes'
                WHERE endereco = '10.0.1.1'
                """);
    }

    @Test
    void numeroDoPainelEhOTotalDaLista() {
        QualidadeResponse q = painelService.qualidade();
        Map<TipoPendencia, ToLongFunction<QualidadeResponse>> campos = Map.of(
                TipoPendencia.SUB_REDES_SEM_VLAN, QualidadeResponse::subRedesSemVlan,
                TipoPendencia.SUB_REDES_SEM_GATEWAY, QualidadeResponse::subRedesSemGateway,
                TipoPendencia.SUB_REDES_SEM_IPS, QualidadeResponse::subRedesSemIps,
                TipoPendencia.IPS_SEM_HOSTNAME, QualidadeResponse::ipsSemHostname,
                TipoPendencia.IPS_SEM_RESPONSAVEL, QualidadeResponse::ipsSemResponsavel,
                TipoPendencia.IPS_PARA_REVISAR, QualidadeResponse::ipsParaRevisar,
                TipoPendencia.IPS_NUNCA_VISTOS, QualidadeResponse::ipsNuncaVistos,
                TipoPendencia.IPS_SEM_ATIVIDADE, QualidadeResponse::ipsSemAtividade,
                TipoPendencia.IPS_ATIVOS_NAO_CADASTRADOS, QualidadeResponse::ipsAtivosNaoCadastrados);

        // Cobre todos os tipos: um tipo novo sem campo no painel faz o teste falhar.
        assertThat(campos.keySet()).containsExactlyInAnyOrder(TipoPendencia.values());
        campos.forEach((tipo, campo) -> {
            var lista = pendenciaService.listar(tipo, null, 0);
            long itens = lista.subRedes().size() + lista.ips().size();
            assertThat(lista.total()).as(tipo.name()).isEqualTo(campo.applyAsLong(q));
            assertThat(itens).as(tipo.name()).isEqualTo(lista.total());
        });
    }

    @Test
    void semIpsConsideraAsFilhasEFiltraPorDominio() throws Exception {
        mvc.perform(get("/api/pendencias").param("tipo", "SUB_REDES_SEM_IPS").with(user("leitor")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.subRedes[*].cidr").value(contains("10.0.2.0/24", "10.9.0.0/30")));

        mvc.perform(get("/api/pendencias").param("tipo", "SUB_REDES_SEM_IPS")
                .param("dominioId", a.toString()).with(user("leitor")))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.subRedes[*].cidr").value(contains("10.0.2.0/24")));
    }

    @Test
    void semGatewayIgnoraLinksEConsideraOFiltroDeDominio() throws Exception {
        // A condição tem um OR: sem os parênteses na consulta, o filtro de domínio
        // quebraria.
        mvc.perform(get("/api/pendencias").param("tipo", "SUB_REDES_SEM_GATEWAY")
                .param("dominioId", a.toString()).with(user("leitor")))
                .andExpect(jsonPath("$.subRedes[*].cidr").value(contains("10.0.0.0/16", "10.0.2.0/24")));
    }

    @Test
    void listaDeIpsEhPaginadaNoServidor() throws Exception {
        for (int n = 1; n <= 101; n++) {
            ip(vrf, "10.0.2." + n);
        }
        // 101 novos + o 10.0.1.2 do cenário = 102 sem hostname.
        mvc.perform(get("/api/pendencias").param("tipo", "IPS_SEM_HOSTNAME").with(user("leitor")))
                .andExpect(jsonPath("$.total").value(102))
                .andExpect(jsonPath("$.ips.length()").value(100));
        mvc.perform(get("/api/pendencias").param("tipo", "IPS_SEM_HOSTNAME")
                .param("pagina", "1").with(user("leitor")))
                .andExpect(jsonPath("$.ips.length()").value(2));
    }

    @Test
    void parametrosInvalidosSaoRecusados() throws Exception {
        mvc.perform(get("/api/pendencias").param("tipo", "DROP_TABLE").with(user("leitor")))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/pendencias").param("tipo", "IPS_SEM_HOSTNAME")
                .param("pagina", "-1").with(user("leitor")))
                .andExpect(status().isBadRequest());
    }
}