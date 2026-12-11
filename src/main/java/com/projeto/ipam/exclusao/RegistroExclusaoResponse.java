package com.projeto.ipam.exclusao;

import java.time.Instant;

public record RegistroExclusaoResponse(Long id, Instant ocorridoEm, String autor, TipoExclusao tipo,
                                       String identificacao, String detalhes, String motivo) {

    static RegistroExclusaoResponse de(RegistroExclusao r) {
        return new RegistroExclusaoResponse(r.getId(), r.getOcorridoEm(), r.getAutor(), r.getTipo(),
                r.getIdentificacao(), r.getDetalhes(), r.getMotivo());
    }
}