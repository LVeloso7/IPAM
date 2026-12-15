package com.projeto.ipam.pendencia;

import java.time.OffsetDateTime;
import java.util.List;

public record AtivoNaoCadastradoResponse(
        String endereco,
        OffsetDateTime ultimoVisto,
        long sessoes,
        List<String> macs,
        List<String> tiposDispositivo,
        long subRedeId,
        String subRedeCidr) {
}