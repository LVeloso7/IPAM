package com.projeto.ipam.dominio;

import java.net.URI;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.security.core.Authentication;

import com.projeto.ipam.comum.ExclusaoRequest;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/dominios")
public class DominioController {

    private final DominioService service;

    public DominioController(DominioService service) {
        this.service = service;
    }

    @GetMapping
    public List<DominioResponse> listar() {
        return service.listar().stream().map(DominioResponse::de).toList();
    }

    @GetMapping("/{id}")
    public DominioResponse buscar(@PathVariable Long id) {
        return DominioResponse.de(service.buscarPorId(id));
    }

    @PostMapping
    public ResponseEntity<DominioResponse> criar(@Valid @RequestBody DominioRequest req,
            UriComponentsBuilder uriBuilder) {
        Dominio dominio = service.criar(req.nome(), req.descricao());
        URI local = uriBuilder.path("/api/dominios/{id}").buildAndExpand(dominio.getId()).toUri();
        return ResponseEntity.created(local).body(DominioResponse.de(dominio));
    }

    @PutMapping("/{id}")
    public DominioResponse atualizar(@PathVariable Long id, @Valid @RequestBody DominioRequest req,
            Authentication autenticacao) {
        return DominioResponse.de(service.atualizar(id, req.nome(), req.descricao(), autenticacao.getName()));
    }

    @GetMapping("/{id}/exclusao")
    public PreviaExclusaoDominio previaExclusao(@PathVariable Long id) {
        return service.previaExclusao(id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void excluir(@PathVariable Long id,
            @Valid @RequestBody(required = false) ExclusaoRequest req,
            Authentication autenticacao) {
        service.excluir(id, autenticacao.getName(), req != null ? req.motivo() : null);
    }
}