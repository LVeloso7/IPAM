package com.projeto.ipam.usuario;

import com.projeto.ipam.seguranca.Perfil;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record NovoUsuarioRequest(
        @NotBlank @Size(max = 255) String login,
        @NotNull Perfil perfil,
        @NotBlank @Size(max = 500) String motivo) {
}