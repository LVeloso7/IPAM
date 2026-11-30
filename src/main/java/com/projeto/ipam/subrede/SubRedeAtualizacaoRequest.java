package com.projeto.ipam.subrede;

import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotNull;

public record SubRedeAtualizacaoRequest(

        @NotNull(message = "O domínio é obrigatório")
        Long dominioId,

        Long vlanId,

        @Size(max = 100, message = "A unidade deve ter no máximo 100 caracteres")
        String unidade,

        @Size(max = 2000, message = "A descrição deve ter no máximo 2000 caracteres")
        String descricao
) {
}