package com.projeto.ipam.busca;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/busca")
public class BuscaController {

    private final BuscaService service;
    private final FichaIpService fichaIpService;

    public BuscaController(BuscaService service, FichaIpService fichaIpService) {
        this.service = service;
        this.fichaIpService = fichaIpService;
    }

    @GetMapping
    public ResultadoBusca buscar(@RequestParam("q") String termo) {
        return service.buscar(termo);
    }

    // O IP vai como parâmetro, e não no caminho: os ":" do IPv6 ficam sem ambiguidade.
    @GetMapping("/ip")
    public FichaIpResponse ficha(@RequestParam("endereco") String endereco) {
        return fichaIpService.ficha(endereco);
    }
}