package com.projeto.ipam.atividade;

import java.util.List;

public record AtividadeObservada(
        String endereco,
        List<String> fortigates,
        String interfaceOrigem,
        String hostname,
        List<String> macs,
        List<String> tiposDispositivo,
        long sessoes) {
}