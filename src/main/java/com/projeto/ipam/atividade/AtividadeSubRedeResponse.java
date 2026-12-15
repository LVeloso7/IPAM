package com.projeto.ipam.atividade;

import java.time.OffsetDateTime;
import java.util.List;

public record AtividadeSubRedeResponse(
        boolean coletaHabilitada,
        ColetaResponse ultimaColeta,          // última concluída que cobriu esta sub-rede
        Long coletaEmAndamento,               // atualização sob demanda desta sub-rede, se houver
        OffsetDateTime atualizacaoLiberadaEm, // null = o botão pode ser usado agora
        List<AtividadeIpResponse> ips) {
}