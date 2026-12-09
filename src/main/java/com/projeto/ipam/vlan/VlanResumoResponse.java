package com.projeto.ipam.vlan;

// Versão resumida para listas e seletores: sem situação nem contagem,
// que exigiriam consultas extras para cada uma das ~280 VLANs.
public record VlanResumoResponse(Long id, Long dominioId, String dominioNome, Integer numero, String nome) {

    static VlanResumoResponse de(Vlan v) {
        return new VlanResumoResponse(v.getId(), v.getDominio().getId(), v.getDominio().getNome(),
                v.getNumero(), v.getNome());
    }
}