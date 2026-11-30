package com.projeto.ipam.dominio;

public record DominioResponse(Long id, String nome, String descricao) {

    public static DominioResponse de(Dominio dominio) {
        return new DominioResponse(dominio.getId(), dominio.getNome(), dominio.getDescricao());
    }
}