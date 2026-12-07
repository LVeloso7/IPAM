package com.projeto.ipam.seguranca;

import java.util.List;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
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

import com.projeto.ipam.usuario.UsuarioService;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.csrf.CsrfToken;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/auth")
public class AutenticacaoController {

    private final AuthenticationManager gerenciador;
    private final UsuarioService usuarioService;

    private final SecurityContextRepository repositorioDeContexto = new HttpSessionSecurityContextRepository();
    private final SecurityContextHolderStrategy estrategia = SecurityContextHolder.getContextHolderStrategy();

    public AutenticacaoController(AuthenticationManager gerenciador, UsuarioService usuarioService) {
        this.gerenciador = gerenciador;
        this.usuarioService = usuarioService;
    }

    @PostMapping("/login")
    public UsuarioResponse entrar(@Valid @RequestBody LoginRequest req,
            HttpServletRequest requisicao,
            HttpServletResponse resposta) {
        Authentication autenticacao = gerenciador.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(req.usuario(), req.senha()));

        // Senha correta, mas o acesso ao IPAM precisa estar ativo.
        Perfil perfil = usuarioService.perfilVigente(autenticacao.getName())
                .orElseThrow(() -> new DisabledException("Acesso ao IPAM desativado"));

        Authentication comPerfil = UsernamePasswordAuthenticationToken.authenticated(
                autenticacao.getPrincipal(), null, List.of(new SimpleGrantedAuthority(perfil.autoridade())));

        requisicao.getSession(true);
        requisicao.changeSessionId();

        SecurityContext contexto = estrategia.createEmptyContext();
        contexto.setAuthentication(comPerfil);
        estrategia.setContext(contexto);
        repositorioDeContexto.saveContext(contexto, requisicao, resposta);

        return new UsuarioResponse(autenticacao.getName(), perfil);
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