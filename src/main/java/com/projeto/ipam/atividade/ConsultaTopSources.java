package com.projeto.ipam.atividade;

import java.time.Instant;
import java.util.List;

@FunctionalInterface
public interface ConsultaTopSources {

    List<LinhaTopSources> topSources(FaixaIpv4 faixa, Instant inicio, Instant fim);
}