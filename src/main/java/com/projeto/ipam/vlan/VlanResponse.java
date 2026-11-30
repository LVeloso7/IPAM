package com.projeto.ipam.vlan;

public record VlanResponse(Long id, Long dominioId, Integer numero, String nome, String descricao) {

    public static VlanResponse de(Vlan vlan) {
        return new VlanResponse(vlan.getId(), vlan.getDominio().getId(),
                vlan.getNumero(), vlan.getNome(), vlan.getDescricao());
    }
}