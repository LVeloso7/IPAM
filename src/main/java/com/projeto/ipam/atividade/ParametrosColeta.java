package com.projeto.ipam.atividade;

import java.time.Duration;
import java.util.List;

public record ParametrosColeta(List<FaixaIpv4> faixas, int limite, int maximoConsultas,
        int tentativas, Duration esperaEntreTentativas,
        int maximoConsultasSobDemanda, Duration janelaSobDemanda, Duration intervaloSobDemanda) {

    public ParametrosColeta {
        if (faixas == null || faixas.isEmpty()) {
            throw new IllegalArgumentException("Informe ao menos uma faixa para coletar");
        }
        if (limite < 1 || tentativas < 1 || maximoConsultas < faixas.size() || maximoConsultasSobDemanda < 1) {
            throw new IllegalArgumentException("Parâmetros de coleta inválidos");
        }
        faixas = List.copyOf(faixas);
    }
}