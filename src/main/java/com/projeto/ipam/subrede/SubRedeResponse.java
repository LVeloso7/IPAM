package com.projeto.ipam.subrede;

import com.projeto.ipam.comum.EnderecoRede;
import com.projeto.ipam.vlan.Vlan;

import java.time.Instant;

public record SubRedeResponse(
        Long id,
        Long vrfId,
        String vrfNome,
        Long dominioId,
        String dominioNome,
        String cidr,
        Long paiId,
        Long vlanId,
        Integer vlanNumero,
        String vlanNome,
        Long vlanDominioId,
        String vlanDominioNome,
        String unidade,
        String descricao,
        Instant criadoEm,
        String criadoPor,
        OcupacaoResponse ocupacao) {

    static SubRedeResponse de(SubRede s, EnderecoRede.Ocupacao ocupacao) {
        Vlan v = s.getVlan();
        return new SubRedeResponse(
                s.getId(),
                s.getVrf().getId(),
                s.getVrf().getNome(),
                s.getDominio().getId(),
                s.getDominio().getNome(),
                s.getCidr(),
                s.getPai() != null ? s.getPai().getId() : null,
                v != null ? v.getId() : null,
                v != null ? v.getNumero() : null,
                v != null ? v.getNome() : null,
                // O domínio da VLAN pode ser diferente do da sub-rede (VLAN compartilhada).
                v != null ? v.getDominio().getId() : null,
                v != null ? v.getDominio().getNome() : null,
                s.getUnidade(),
                s.getDescricao(),
                s.getCriadoEm(),
                s.getCriadoPor(),
                OcupacaoResponse.de(ocupacao));
    }
}