package com.projeto.ipam.vlan;

public record VlanPadraoResponse(Long id, Integer numero, String nome, String descricao) {

    public static VlanPadraoResponse de(VlanPadrao vlan) {
        return new VlanPadraoResponse(vlan.getId(), vlan.getNumero(), vlan.getNome(), vlan.getDescricao());
    }
}