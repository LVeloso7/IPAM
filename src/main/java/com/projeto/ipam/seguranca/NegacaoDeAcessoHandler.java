package com.projeto.ipam.seguranca;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

// Responde 403 no formato ProblemDetail, indicando se faltou permissão ou o token de CSRF.
public class NegacaoDeAcessoHandler implements AccessDeniedHandler {

    @Override
    public void handle(HttpServletRequest requisicao, HttpServletResponse resposta,
                       AccessDeniedException excecao) throws IOException {
        boolean csrf = excecao instanceof CsrfException;
        String codigo = csrf ? "CSRF" : "PERFIL";
        String detalhe = csrf
                ? "Token de proteção ausente ou inválido. Recarregue a página e tente de novo."
                : "Seu perfil de acesso não permite esta operação.";

        resposta.setStatus(HttpServletResponse.SC_FORBIDDEN);
        resposta.setContentType("application/problem+json");
        resposta.setCharacterEncoding(StandardCharsets.UTF_8.name());
        resposta.getWriter().write("""
                {"status": 403, "title": "Forbidden", "detail": "%s", "codigo": "%s"}"""
                .formatted(detalhe, codigo));
    }
}