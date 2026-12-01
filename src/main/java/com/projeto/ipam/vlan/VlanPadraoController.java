package com.projeto.ipam.vlan;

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

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/vlans-padrao")
public class VlanPadraoController {

    private final VlanPadraoService service;

    public VlanPadraoController(VlanPadraoService service) {
        this.service = service;
    }

    @GetMapping
    public List<VlanPadraoResponse> listar() {
        return service.listar().stream().map(VlanPadraoResponse::de).toList();
    }

    @PostMapping
    public ResponseEntity<VlanPadraoResponse> criar(@Valid @RequestBody VlanRequest req,
                                                    UriComponentsBuilder uriBuilder) {
        VlanPadrao vlan = service.criar(req.numero(), req.nome(), req.descricao());
        URI local = uriBuilder.path("/api/vlans-padrao/{id}").buildAndExpand(vlan.getId()).toUri();
        return ResponseEntity.created(local).body(VlanPadraoResponse.de(vlan));
    }

    @PutMapping("/{id}")
    public VlanPadraoResponse atualizar(@PathVariable Long id, @Valid @RequestBody VlanRequest req) {
        return VlanPadraoResponse.de(service.atualizar(id, req.numero(), req.nome(), req.descricao()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void excluir(@PathVariable Long id) {
        service.excluir(id);
    }
}