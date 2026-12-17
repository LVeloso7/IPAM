package com.projeto.ipam.historico;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

// Só Administração: a regra de /api/auditoria/** no SegurancaConfig já cobre esta rota.
@RestController
public class AuditoriaAlteracaoController {

    private final AuditoriaAlteracaoService service;

    public AuditoriaAlteracaoController(AuditoriaAlteracaoService service) {
        this.service = service;
    }

    @GetMapping("/api/auditoria/alteracoes")
    public List<RegistroAlteracaoResponse> listar() {
        return service.listar();
    }
}