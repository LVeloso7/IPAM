package com.projeto.ipam.exclusao;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auditoria/exclusoes")
public class AuditoriaExclusaoController {

    private final AuditoriaExclusaoService service;

    public AuditoriaExclusaoController(AuditoriaExclusaoService service) {
        this.service = service;
    }

    @GetMapping
    public List<RegistroExclusaoResponse> listar() {
        return service.listar();
    }
}