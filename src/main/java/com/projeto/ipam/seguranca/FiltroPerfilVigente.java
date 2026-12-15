package com.projeto.ipam.seguranca;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.web.filter.OncePerRequestFilter;

import com.projeto.ipam.usuario.UsuarioService;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

// Substitui as permissões da autenticação pelo perfil vigente no banco, a cada requisição.
// Não é um @Component: assim o Spring não o registra uma segunda vez fora da cadeia de segurança.
public class FiltroPerfilVigente extends OncePerRequestFilter {

    private final UsuarioService usuarios;
    private final SecurityContextHolderStrategy estrategia = SecurityContextHolder.getContextHolderStrategy();

    public FiltroPerfilVigente(UsuarioService usuarios) {
        this.usuarios = usuarios;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest requisicao, HttpServletResponse resposta,
                                    FilterChain cadeia) throws ServletException, IOException {
        Authentication atual = estrategia.getContext().getAuthentication();
        if (atual == null || !atual.isAuthenticated() || atual instanceof AnonymousAuthenticationToken) {
            cadeia.doFilter(requisicao, resposta);
            return;
        }

        Optional<Perfil> perfil = usuarios.perfilVigente(atual.getName());
        if (perfil.isEmpty()) {
            recusarDesativado(requisicao, resposta);
            return;
        }

        UsernamePasswordAuthenticationToken comPerfil = UsernamePasswordAuthenticationToken.authenticated(
                atual.getPrincipal(), null, List.of(new SimpleGrantedAuthority(perfil.get().autoridade())));
        comPerfil.setDetails(atual.getDetails());

        SecurityContext contexto = estrategia.createEmptyContext();
        contexto.setAuthentication(comPerfil);
        estrategia.setContext(contexto);

        cadeia.doFilter(requisicao, resposta);
    }

    // Usuário desativado: encerra a sessão na hora e responde 401.
    private void recusarDesativado(HttpServletRequest requisicao, HttpServletResponse resposta) throws IOException {
        estrategia.clearContext();
        HttpSession sessao = requisicao.getSession(false);
        if (sessao != null) {
            sessao.invalidate();
        }
        resposta.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        resposta.setContentType("application/problem+json");
        resposta.setCharacterEncoding(StandardCharsets.UTF_8.name());
        resposta.getWriter().write("""
                {"status": 401, "title": "Unauthorized", \
                "detail": "Seu acesso ao IPAM não está liberado. Procure um administrador do sistema.", \
                "codigo": "DESATIVADO"}""");
    }
}