package com.projeto.ipam.atividade;

import java.time.OffsetDateTime;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ColetaResponse(
        long id,
        String origem,
        String situacao,
        String faixa,
        OffsetDateTime janelaInicio,
        OffsetDateTime janelaFim,
        OffsetDateTime iniciadaEm,
        OffsetDateTime concluidaEm,
        int consultas,
        int ipsRegistrados,
        int ipsDescobertos,
        int ipsExpirados,
        String solicitadaPor,
        String erro) {

    /* Para quem não é administrador: sem quem pediu e sem a mensagem técnica do erro. */
    public ColetaResponse semDetalhes() {
        return new ColetaResponse(id, origem, situacao, faixa, janelaInicio, janelaFim, iniciadaEm,
                concluidaEm, consultas, ipsRegistrados, ipsDescobertos, ipsExpirados, null, null);
    }
}
