package com.projeto.ipam.vlan;

public record VlanResponse(
        Long id,
        Long dominioId,
        Integer numero,
        String nome,
        String descricao,
        SituacaoVlan situacao,
        String nomePadrao,
        long quantidadeSubRedes) {

    static VlanResponse de(Vlan vlan, SituacaoVlan situacao, String nomePadrao, long quantidadeSubRedes) {
        return new VlanResponse(
                vlan.getId(),
                vlan.getDominio().getId(),
                vlan.getNumero(),
                vlan.getNome(),
                vlan.getDescricao(),
                situacao,
                nomePadrao,
                quantidadeSubRedes);
    }
}