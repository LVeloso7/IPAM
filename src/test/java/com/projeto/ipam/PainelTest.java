package com.projeto.ipam;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.projeto.ipam.seguranca.Perfil;

class PainelTest extends TesteIntegracao {

    @BeforeEach
    void leitor() {
        usuario("leitor", Perfil.LEITURA);
    }

    @Test
    void ocupacaoPorDominioSomaSoSubRedesDeTopo() throws Exception {
        Long vrf = vrf("Global");
        Long a = dominio("A");
        Long b = dominio("B");
        Long c = dominio("C");

        // A: /24 com uma filha /26 do próprio domínio (2 IPs nela).
        subRede(vrf, a, "10.0.0.0/24");
        subRede(vrf, a, "10.0.0.0/26");
        ip(vrf, "10.0.0.10");
        ip(vrf, "10.0.0.11");
        // B: /25 recortado do bloco de A, mas pertencente a outro domínio.
        subRede(vrf, b, "10.0.0.128/25");
        // C: só IPv6. Conta como sub-rede, mas fica fora da ocupação.
        subRede(vrf, c, "fd00:1::/64");

        // A: só o /24 é topo. Ocupados = /26 (64) + /25 (128) + reservados fora das
        // filhas (nenhum: .0 está no /26 e .255 no /25) = 192 de 256.
        // Somar também o /26 daria 196 (contaria a filha duas vezes).
        // B: o /25 é topo (a mãe é de outro domínio): só rede e broadcast, 2 de 128.
        // C: sem sub-redes: 0 de 0.
        mvc.perform(get("/api/painel/dominios").with(user("leitor")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].nome").value("A"))
                .andExpect(jsonPath("$[0].subRedes").value(2))
                .andExpect(jsonPath("$[0].enderecosIp").value(2))
                .andExpect(jsonPath("$[0].ocupacao.total").value("256"))
                .andExpect(jsonPath("$[0].ocupacao.ocupados").value("192"))
                .andExpect(jsonPath("$[0].ocupacao.percentual").value(75.0))
                .andExpect(jsonPath("$[1].nome").value("B"))
                .andExpect(jsonPath("$[1].ocupacao.ocupados").value("2"))
                .andExpect(jsonPath("$[1].ocupacao.total").value("128"))
                .andExpect(jsonPath("$[2].nome").value("C"))
                .andExpect(jsonPath("$[2].subRedes").value(1))
                .andExpect(jsonPath("$[2].ocupacao.total").value("0"))
                .andExpect(jsonPath("$[2].ocupacao.percentual").value(0.0))
                .andExpect(jsonPath("$[2].subRedes").value(1));
    }

    @Test
    void qualidadeContaCadastrosIncompletos() throws Exception {
        Long vrf = vrf("Global");
        Long a = dominio("A");
        subRede(vrf, a, "10.1.0.0/24"); // sem VLAN e sem gateway
        subRede(vrf, a, "10.2.0.0/30"); // sem VLAN; link /30 não entra em "sem gateway"
        ip(vrf, "10.1.0.5"); // sem hostname e sem responsável

        mvc.perform(get("/api/painel/qualidade").with(user("leitor")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subRedesSemVlan").value(2))
                .andExpect(jsonPath("$.subRedesSemGateway").value(1))
                .andExpect(jsonPath("$.ipsSemHostname").value(1))
                .andExpect(jsonPath("$.ipsSemResponsavel").value(1))
                .andExpect(jsonPath("$.ipsParaRevisar").value(0));
    }

    @Test
    void painelExigeAutenticacao() throws Exception {
        mvc.perform(get("/api/painel/dominios")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/painel/qualidade")).andExpect(status().isUnauthorized());
    }
}