package com.projeto.ipam.pendencia;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/pendencias")
public class PendenciaController {

    private final PendenciaService service;

    public PendenciaController(PendenciaService service) {
        this.service = service;
    }

    // Um tipo fora do enum é recusado pelo Spring com 400 antes de chegar aqui.
    @GetMapping
    public PendenciasResponse listar(@RequestParam TipoPendencia tipo,
                                     @RequestParam(required = false) Long dominioId,
                                     @RequestParam(defaultValue = "0") int pagina) {
        return service.listar(tipo, dominioId, pagina);
    }
}