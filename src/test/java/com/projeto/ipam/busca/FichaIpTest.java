package com.projeto.ipam.busca;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.projeto.ipam.TesteIntegracao;
import com.projeto.ipam.seguranca.Perfil;

class FichaIpTest extends TesteIntegracao {

    @Autowired
    private FichaIpService fichas;

    @BeforeEach
    void cenario() {
        usuario("leitor", Perfil.LEITURA);
        var vrf = vrf("Global");
        var dominio = dominio("A");
        subRede(vrf, dominio, "10.0.1.0/24");
        subRede(vrf, dominio, "10.0.1.128/25");

        jdbc.update("""
                INSERT INTO endereco_ip (sub_rede_id, vrf_id, endereco, hostname, status, criado_por)
                SELECT id, vrf_id, CAST('10.0.1.200' AS inet), 'srv-arquivos', 'EM_USO', 'ana'
                  FROM sub_rede WHERE cidr = '10.0.1.128/25'
                """);
        jdbc.update("""
                INSERT INTO atividade_ip (endereco, primeiro_visto, ultimo_visto, sessoes, fortigates,
                                          interface_origem, macs)
                VALUES ('10.0.1.200', now() - interval '3 days', now() - interval '1 hour', 42,
                        '{FG100FTK00000001}', 'port5', '{00:11:22:33:44:55}')
                """);
    }

    @Test
    void ipCadastradoEVistoTrazTudo() {
        FichaIpResponse f = fichas.ficha("10.0.1.200");

        assertThat(f.cadastro().hostname()).isEqualTo("srv-arquivos");
        assertThat(f.subRede().cidr()).isEqualTo("10.0.1.128/25");   // a mais específica
        assertThat(f.atividade().sessoes()).isEqualTo(42);
        assertThat(f.atividade().fortigates()).containsExactly("FG100FTK00000001");
        assertThat(f.atividade().interfaceOrigem()).isEqualTo("port5");
        assertThat(f.atividade().macs()).containsExactly("00:11:22:33:44:55");
    }

    @Test
    void ipSemCadastroNemAtividadeMostraSoARede() {
        FichaIpResponse f = fichas.ficha("10.0.1.7");

        assertThat(f.cadastro()).isNull();
        assertThat(f.atividade()).isNull();
        assertThat(f.subRede().cidr()).isEqualTo("10.0.1.0/24");
        assertThat(fichas.ficha("8.8.8.8").subRede()).isNull();
    }

    @Test
    void enderecoInvalidoRecebe400() throws Exception {
        mvc.perform(get("/api/busca/ip").param("endereco", "10.0.1").with(user("leitor")))
                .andExpect(status().isBadRequest());
    }
}