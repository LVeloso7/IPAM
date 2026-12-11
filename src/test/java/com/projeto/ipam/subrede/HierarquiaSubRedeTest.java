package com.projeto.ipam.subrede;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.projeto.ipam.TesteIntegracao;
import com.projeto.ipam.comum.ConflitoException;

class HierarquiaSubRedeTest extends TesteIntegracao {

    private Long vrf;
    private Long dominio;

    @BeforeEach
    void preparar() {
        vrf = vrf("Teste");
        dominio = dominio("Teste");
    }

    @Test
    void calculaOPaiEReorganizaAoCriarUmBlocoMaior() {
        SubRedeResponse r24 = subRede(vrf, dominio, "10.0.5.0/24");
        SubRedeResponse r26 = subRede(vrf, dominio, "10.0.5.0/26");
        assertThat(r26.paiId()).isEqualTo(r24.id());

        SubRedeResponse r16 = subRede(vrf, dominio, "10.0.0.0/16");

        // A /16 adota a /24, mas a /26 continua filha da /24.
        assertThat(subRedeService.buscarPorId(r24.id()).paiId()).isEqualTo(r16.id());
        assertThat(subRedeService.buscarPorId(r26.id()).paiId()).isEqualTo(r24.id());
    }

        @Test
    void promoveAsFilhasAoExcluirOPai() {
        SubRedeResponse r16 = subRede(vrf, dominio, "10.0.0.0/16");
        SubRedeResponse r24 = subRede(vrf, dominio, "10.0.5.0/24");

        subRedeService.excluir(r16.id(), USUARIO, null);

        assertThat(subRedeService.buscarPorId(r24.id()).paiId()).isNull();
    }

    @Test
    void recusaDuplicadaNaMesmaVrfMasAceitaEmOutra() {
        subRede(vrf, dominio, "10.0.5.0/24");

        assertThatThrownBy(() -> subRede(vrf, dominio, "10.0.5.0/24"))
                .isInstanceOf(ConflitoException.class);

        Long outraVrf = vrf("Automação");
        assertThat(subRede(outraVrf, dominio, "10.0.5.0/24").id()).isNotNull();
    }

    @Test
    void moveOsIpsParaASubRedeMaisEspecifica() {
        SubRedeResponse r24 = subRede(vrf, dominio, "10.0.5.0/24");
        ip(vrf, "10.0.5.10");
        ip(vrf, "10.0.5.100");

        SubRedeResponse r26 = subRede(vrf, dominio, "10.0.5.0/26");

        assertThat(enderecoIpService.buscarPorEndereco(vrf, "10.0.5.10").subRedeId()).isEqualTo(r26.id());
        assertThat(enderecoIpService.buscarPorEndereco(vrf, "10.0.5.100").subRedeId()).isEqualTo(r24.id());
    }

    @Test
    void recusaSubRedeCujoEnderecoDeRedeJaEstaCadastradoComoIp() {
        subRede(vrf, dominio, "10.0.5.0/24");
        ip(vrf, "10.0.5.128");

        assertThatThrownBy(() -> subRede(vrf, dominio, "10.0.5.128/25"))
                .isInstanceOf(ConflitoException.class)
                .hasMessageContaining("10.0.5.128");
    }

    @Test
    void bloqueiaAExclusaoDeSubRedeComIps() {
        SubRedeResponse r24 = subRede(vrf, dominio, "10.0.5.0/24");
        ip(vrf, "10.0.5.10");

        assertThatThrownBy(() -> subRedeService.excluir(r24.id(), USUARIO, null))
                .isInstanceOf(ConflitoException.class);
    }
}