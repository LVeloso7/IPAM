package com.projeto.ipam.usuario;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record JustificativaRequest(
        @NotBlank(message = "A justificativa é obrigatória")
        @Size(min = 5, max = 500, message = "A justificativa deve ter entre 5 e 500 caracteres")
        String motivo) {
}