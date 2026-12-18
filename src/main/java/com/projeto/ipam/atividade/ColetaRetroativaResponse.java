package com.projeto.ipam.atividade;

import java.time.Instant;

// O que foi agendado: quantos dias e o período total coberto.
public record ColetaRetroativaResponse(int dias, Instant inicio, Instant fim) {
}