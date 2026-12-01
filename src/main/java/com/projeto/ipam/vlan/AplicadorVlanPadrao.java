package com.projeto.ipam.vlan;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.projeto.ipam.dominio.Dominio;

// Cria no domínio as VLANs do catálogo que ainda não existem nele.
// Nunca altera nem remove VLANs existentes.
@Component
public class AplicadorVlanPadrao {

    private final VlanRepository vlanRepository;
    private final VlanPadraoRepository padraoRepository;

    public AplicadorVlanPadrao(VlanRepository vlanRepository, VlanPadraoRepository padraoRepository) {
        this.vlanRepository = vlanRepository;
        this.padraoRepository = padraoRepository;
    }

    public int aplicar(Dominio dominio) {
        Set<Integer> existentes = vlanRepository.findByDominioIdOrderByNumeroAsc(dominio.getId())
                .stream()
                .map(Vlan::getNumero)
                .collect(Collectors.toSet());

        List<Vlan> novas = padraoRepository.findAllByOrderByNumeroAsc().stream()
                .filter(padrao -> !existentes.contains(padrao.getNumero()))
                .map(padrao -> new Vlan(dominio, padrao.getNumero(), padrao.getNome(), padrao.getDescricao()))
                .toList();

        vlanRepository.saveAll(novas);
        return novas.size();
    }
}