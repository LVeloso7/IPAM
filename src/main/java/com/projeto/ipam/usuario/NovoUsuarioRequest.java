package com.projeto.ipam.usuario;

import com.projeto.ipam.seguranca.Perfil;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record NovoUsuarioRequest(
        @NotBlank(message = "Informe o e-mail")
        @Size(max = 255, message = "O e-mail deve ter no máximo 255 caracteres")
        String email,

        @NotNull(message = "Escolha o perfil")
        Perfil perfil) {
}