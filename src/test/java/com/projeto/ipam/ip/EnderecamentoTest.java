package com.projeto.ipam.ip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.projeto.ipam.TesteIntegracao;
import com.projeto.ipam.comum.ConflitoException;
import com.projeto.ipam.subrede.OcupacaoResponse;
import com.projeto.ipam.subrede.SubRedeResponse;

class EnderecamentoTest extends TesteIntegracao {

    private Long vrf;
    private Long dominio;

    @BeforeEach
    void preparar() {
        vrf = vrf("Teste");
        dominio = dominio("Teste");
    }

    @Test
    void ocupacaoConsideraFilhasIpsEReservadosSemContarDuasVezes() {
        SubRedeResponse r24 = subRede(vrf, dominio, "10.0.5.0/24");
        subRede(vrf, dominio, "10.0.5.0/26");
        ip(vrf, "10.0.5.100");

        OcupacaoResponse ocupacao = subRedeService.buscarPorId(r24.id()).ocupacao();

        // 64 da /26, mais 1 IP, mais o broadcast .255 (o .0 está dentro da /26).
        assertThat(ocupacao.ocupados()).isEqualTo("66");
        assertThat(ocupacao.percentual()).isEqualTo(25.8);
    }

    @Test
    void proximoLivrePulaAFaixaDasFilhasEOsUsados() {
        SubRedeResponse r24 = subRede(vrf, dominio, "10.0.5.0/24");
        subRede(vrf, dominio, "10.0.5.0/26");
        ip(vrf, "10.0.5.64");

        assertThat(enderecoIpService.proximoLivre(r24.id()).endereco()).isEqualTo("10.0.5.65");
    }

    @Test
    void permiteApenasUmGatewayPorSubRede() {
        subRede(vrf, dominio, "10.0.5.0/24");
        enderecoIpService.criar(vrf, "10.0.5.1", null, null, null, true, null, null, USUARIO);

        assertThatThrownBy(() ->
                enderecoIpService.criar(vrf, "10.0.5.2", null, null, null, true, null, null, USUARIO))
                .isInstanceOf(ConflitoException.class)
                .hasMessageContaining("10.0.5.1");
    }

    @Test
    void recusaIpForaDeQualquerSubRede() {
        subRede(vrf, dominio, "10.0.5.0/24");

        assertThatThrownBy(() -> ip(vrf, "192.168.99.10"))
                .isInstanceOf(ConflitoException.class);
    }
}