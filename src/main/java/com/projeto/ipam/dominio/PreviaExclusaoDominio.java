package com.projeto.ipam.dominio;

import java.util.List;

public record PreviaExclusaoDominio(
        String nome,
        long subRedes,
        List<String> vlans,              // excluídas junto
        List<String> vlansEmUsoExterno,  // impedem a exclusão
        boolean podeExcluir,
        String bloqueio) {
}