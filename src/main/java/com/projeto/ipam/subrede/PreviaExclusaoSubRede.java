package com.projeto.ipam.subrede;

public record PreviaExclusaoSubRede(
        String cidr,
        long ips,
        long filhas,
        String destinoFilhas,   // CIDR da mãe; null = as filhas vão para o topo
        boolean podeExcluir,
        String bloqueio) {
}