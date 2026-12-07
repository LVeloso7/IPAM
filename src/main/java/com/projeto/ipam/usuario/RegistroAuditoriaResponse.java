package com.projeto.ipam.usuario;

import java.time.Instant;

public record RegistroAuditoriaResponse(Long id, Instant ocorridoEm, String autor, String usuarioAlvo,
                                        AcaoAuditoria acao, String valorAnterior, String valorNovo,
                                        String motivo) {

    static RegistroAuditoriaResponse de(RegistroAuditoria r) {
        return new RegistroAuditoriaResponse(r.getId(), r.getOcorridoEm(), r.getAutor(), r.getUsuarioAlvo(),
                r.getAcao(), r.getValorAnterior(), r.getValorNovo(), r.getMotivo());
    }
}