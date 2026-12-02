package com.projeto.ipam.seguranca;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.csrf.CsrfToken;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/auth")
public class AutenticacaoController {

    private final AuthenticationManager gerenciador;
    private final SecurityContextRepository repositorioDeContexto = new HttpSessionSecurityContextRepository();
    private final SecurityContextHolderStrategy estrategia = SecurityContextHolder.getContextHolderStrategy();

    public AutenticacaoController(AuthenticationManager gerenciador) {
        this.gerenciador = gerenciador;
    }

    @PostMapping("/login")
    public UsuarioResponse entrar(@Valid @RequestBody LoginRequest req,
            HttpServletRequest requisicao,
            HttpServletResponse resposta) {
        // Lança AuthenticationException se usuário ou senha estiverem errados.
        Authentication autenticacao = gerenciador.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(req.usuario(), req.senha()));

        // Proteção contra fixação de sessão: o ID da sessão muda no login.
        requisicao.getSession(true);
        requisicao.changeSessionId();

        SecurityContext contexto = estrategia.createEmptyContext();
        contexto.setAuthentication(autenticacao);
        estrategia.setContext(contexto);
        repositorioDeContexto.saveContext(contexto, requisicao, resposta);

        return paraResposta(autenticacao);
    }

    @GetMapping("/sessao")
    public UsuarioResponse sessao(Authentication autenticacao) {
        return paraResposta(autenticacao);
    }

    // O token de CSRF da sessão atual, para o frontend enviar nas requisições que
    // alteram dados.
    @GetMapping("/csrf")
    public TokenCsrfResponse csrf(CsrfToken token) {
        return new TokenCsrfResponse(token.getHeaderName(), token.getToken());
    }

    private UsuarioResponse paraResposta(Authentication autenticacao) {
        Perfil perfil = Perfil.maisAlto(autenticacao.getAuthorities())
                .orElseThrow(() -> new AccessDeniedException("Usuário sem perfil de acesso ao IPAM"));
        return new UsuarioResponse(autenticacao.getName(), perfil);
    }
}