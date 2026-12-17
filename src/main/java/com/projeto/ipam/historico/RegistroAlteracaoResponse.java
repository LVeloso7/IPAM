package com.projeto.ipam.historico;

import java.time.OffsetDateTime;

public record RegistroAlteracaoResponse(
        long id,
        OffsetDateTime ocorridoEm,
        String autor,
        String tipo,
        long itemId,
        String identificacao,
        String campo,
        String valorAnterior,
        String valorNovo) {
}