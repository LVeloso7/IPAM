package com.projeto.ipam.painel;

import com.projeto.ipam.subrede.OcupacaoResponse;

public record DominioOcupacaoResponse(
        Long dominioId,
        String nome,
        long subRedes,
        long enderecosIp,
        OcupacaoResponse ocupacao) {
}