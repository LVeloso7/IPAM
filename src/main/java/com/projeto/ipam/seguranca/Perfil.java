package com.projeto.ipam.seguranca;

import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.security.core.GrantedAuthority;

// Em ordem crescente de permissões: cada perfil inclui os anteriores.
public enum Perfil {
    LEITURA,
    OPERACAO,
    ADMINISTRACAO;

    public String autoridade() {
        return "ROLE_" + name();
    }

    // O perfil mais alto entre as autoridades de um usuário, se houver algum.
    public static Optional<Perfil> maisAlto(Collection<? extends GrantedAuthority> autoridades) {
        Set<String> nomes = autoridades.stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
        return Arrays.stream(values())
                .filter(perfil -> nomes.contains(perfil.autoridade()))
                .max(Comparator.naturalOrder());
    }
}