package com.projeto.ipam.comum;

import jakarta.validation.constraints.Size;

// Corpo opcional do DELETE. O motivo não vai na URL: URLs ficam em logs de acesso.
public record ExclusaoRequest(
        @Size(max = 500, message = "O motivo pode ter no máximo 500 caracteres") String motivo) {
}