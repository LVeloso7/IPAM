package com.projeto.ipam.usuario;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

// Toda a classe é só para Administração (regra de /api/usuarios no SegurancaConfig).
@RestController
@RequestMapping("/api/usuarios")
public class UsuarioController {

    private final UsuarioService service;

    public UsuarioController(UsuarioService service) {
        this.service = service;
    }

    @GetMapping
    public List<UsuarioResponse> listar() {
        return service.listar();
    }

    // O caminho já vem do @RequestMapping da classe: POST /api/usuarios.
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UsuarioResponse cadastrar(@Valid @RequestBody NovoUsuarioRequest dados, Authentication autenticacao) {
        return service.cadastrar(dados.login(), dados.perfil(), dados.motivo(), autenticacao.getName());
    }

    @GetMapping("/auditoria")
    public List<RegistroAuditoriaResponse> auditoria() {
        return service.listarAuditoria();
    }

    @PutMapping("/{id}/perfil")
    public UsuarioResponse alterarPerfil(@PathVariable Long id,
            @Valid @RequestBody AlteracaoPerfilRequest req,
            Authentication autenticacao) {
        return service.alterarPerfil(id, req.perfil(), req.motivo(), autenticacao.getName());
    }

    @PostMapping("/{id}/desativar")
    public UsuarioResponse desativar(@PathVariable Long id, @Valid @RequestBody JustificativaRequest req,
            Authentication autenticacao) {
        return service.desativar(id, req.motivo(), autenticacao.getName());
    }

    @PostMapping("/{id}/reativar")
    public UsuarioResponse reativar(@PathVariable Long id, @Valid @RequestBody JustificativaRequest req,
            Authentication autenticacao) {
        return service.reativar(id, req.motivo(), autenticacao.getName());
    }
}