package com.projeto.ipam.atividade;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AtividadeController {

    private final AtividadeService service;

    public AtividadeController(AtividadeService service) {
        this.service = service;
    }

    @GetMapping("/api/sub-redes/{id}/atividade")
    public AtividadeSubRedeResponse daSubRede(@PathVariable long id) {
        return service.daSubRede(id);
    }

    @PostMapping("/api/sub-redes/{id}/atividade/atualizar")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ColetaResponse atualizar(@PathVariable long id, Authentication autenticacao) {
        return service.solicitarAtualizacao(id, autenticacao.getName());
    }

    @GetMapping("/api/coletas/{id}")
    public ColetaResponse coleta(@PathVariable long id) {
        return service.coleta(id);
    }

    @GetMapping("/api/coletas")
    public List<ColetaResponse> recentes() {
        return service.recentes();
    }
}