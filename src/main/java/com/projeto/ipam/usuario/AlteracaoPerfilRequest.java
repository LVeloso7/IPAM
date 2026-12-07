package com.projeto.ipam.usuario;

import com.projeto.ipam.seguranca.Perfil;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AlteracaoPerfilRequest(
        @NotNull(message = "O perfil é obrigatório")
        Perfil perfil,

        @NotBlank(message = "A justificativa é obrigatória")
        @Size(min = 5, max = 500, message = "A justificativa deve ter entre 5 e 500 caracteres")
        String motivo) {
}