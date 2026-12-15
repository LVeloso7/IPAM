package com.projeto.ipam.atividade;

import java.time.OffsetDateTime;
import java.util.List;

public record AtividadeIpResponse(
        String endereco,
        OffsetDateTime primeiroVisto,
        OffsetDateTime ultimoVisto,
        long sessoes,
        String hostname,
        List<String> macs,
        List<String> tiposDispositivo) {
}