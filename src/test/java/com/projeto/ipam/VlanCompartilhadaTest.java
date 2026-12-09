package com.projeto.ipam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import com.projeto.ipam.comum.RecursoNaoEncontradoException;
import com.projeto.ipam.subrede.SubRedeResponse;

// Opção B: uma sub-rede pode usar a VLAN de outro domínio (ex.: VLAN de trânsito
// compartilhada), mas a VLAN continua pertencendo a um único domínio e a
// integridade da referência continua garantida pelo banco.
class VlanCompartilhadaTest extends TesteIntegracao {

    @Test
    void subRedeAceitaVlanDeOutroDominioEMostraODominioDaVlan() {
        Long vrf = vrf("Global");
        Long comercial = dominio("COMERCIAL");
        Long hostweb = dominio("HOSTWEB");
        Long vlanTransito = vlan(comercial, 110, "VPN_TRANSITO");

        SubRedeResponse s = subRedeComVlan(vrf, hostweb, "10.50.0.0/30", vlanTransito);

        assertThat(s.dominioNome()).isEqualTo("HOSTWEB");
        assertThat(s.vlanId()).isEqualTo(vlanTransito);
        assertThat(s.vlanDominioId()).isEqualTo(comercial);
        assertThat(s.vlanDominioNome()).isEqualTo("COMERCIAL");
    }

    @Test
    void vlanInexistenteContinuaSendoRecusada() {
        Long vrf = vrf("Global");
        Long hostweb = dominio("HOSTWEB");

        assertThatThrownBy(() -> subRedeComVlan(vrf, hostweb, "10.50.0.0/30", 9999L))
                .isInstanceOf(RecursoNaoEncontradoException.class);
    }

    @Test
    void bancoImpedeExcluirVlanEmUsoPorSubRedeDeOutroDominio() {
        Long vrf = vrf("Global");
        Long comercial = dominio("COMERCIAL");
        Long hostweb = dominio("HOSTWEB");
        Long vlanTransito = vlan(comercial, 110, "VPN_TRANSITO");
        subRedeComVlan(vrf, hostweb, "10.50.0.0/30", vlanTransito);

        // Vai direto ao banco, sem passar pelo Service: prova que a proteção é da
        // fk_subrede_vlan, e não só de uma verificação em Java que poderia ser contornada.
        assertThatThrownBy(() -> jdbc.update("DELETE FROM vlan WHERE id = ?", vlanTransito))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // A criação da VLAN é só preparação do cenário, por isso vai direto por SQL.
    private Long vlan(Long dominioId, int numero, String nome) {
        return jdbc.queryForObject(
                "INSERT INTO vlan (dominio_id, numero, nome) VALUES (?, ?, ?) RETURNING id",
                Long.class, dominioId, numero, nome);
    }

    private SubRedeResponse subRedeComVlan(Long vrfId, Long dominioId, String cidr, Long vlanId) {
        return subRedeService.criar(vrfId, dominioId, cidr, vlanId, null, null, USUARIO);
    }
}