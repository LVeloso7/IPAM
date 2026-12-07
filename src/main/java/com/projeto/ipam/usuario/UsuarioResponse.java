package com.projeto.ipam.usuario;

import java.time.Instant;

import com.projeto.ipam.seguranca.Perfil;

public record UsuarioResponse(Long id, String login, Perfil perfil, boolean ativo,
                              Instant criadoEm, Instant ultimoAcesso) {

    static UsuarioResponse de(Usuario u) {
        return new UsuarioResponse(u.getId(), u.getLogin(), u.getPerfil(), u.isAtivo(),
                u.getCriadoEm(), u.getUltimoAcesso());
    }
}