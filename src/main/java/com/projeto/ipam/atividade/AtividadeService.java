package com.projeto.ipam.atividade;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import jakarta.annotation.PreDestroy;

@Service
public class AtividadeService {

    private static final Logger log = LoggerFactory.getLogger(AtividadeService.class);

    private final AtividadeRepository atividades;
    private final RegistroColetaRepository coletas;
    private final ObjectProvider<ColetorAtividade> coletor;
    private final Clock relogio = Clock.systemUTC();
    private final ExecutorService execucao = Executors.newVirtualThreadPerTaskExecutor();

    public AtividadeService(AtividadeRepository atividades, RegistroColetaRepository coletas,
            ObjectProvider<ColetorAtividade> coletor) {
        this.atividades = atividades;
        this.coletas = coletas;
        this.coletor = coletor;
    }

    public AtividadeSubRedeResponse daSubRede(long subRedeId) {
        String cidr = cidr(subRedeId);
        ColetorAtividade c = coletor.getIfAvailable();
        OffsetDateTime liberadaEm = c == null ? null : liberadaEm(cidr, c.parametros().intervaloSobDemanda())
                .map(t -> t.atOffset(ZoneOffset.UTC)).orElse(null);
        return new AtividadeSubRedeResponse(
                c != null,
                coletas.ultimaConcluida(cidr).map(ColetaResponse::semDetalhes).orElse(null),
                coletas.emAndamento(cidr).orElse(null),
                liberadaEm,
                atividades.listarDaSubRede(subRedeId));
    }

    public ColetaResponse solicitarAtualizacao(long subRedeId, String usuario) {
        ColetorAtividade c = coletor.getIfAvailable();
        if (c == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "A coleta do FortiAnalyzer está desligada.");
        }
        String cidr = cidr(subRedeId);
        FaixaIpv4 faixa;
        try {
            faixa = FaixaIpv4.de(cidr);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "A atualização sob demanda ainda é só para sub-redes IPv4.");
        }
        ParametrosColeta p = c.parametros();
        coletas.encerrarInterrompidas(ColetorAtividade.SEM_SINAL);

        Instant fim = relogio.instant();
        Instant inicio = fim.minus(p.janelaSobDemanda());
        Optional<Long> id;
        try {
            id = coletas.iniciarSobDemanda(usuario, faixa, inicio, fim, p.intervaloSobDemanda());
        } catch (DuplicateKeyException outraEmAndamento) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Outra atualização está em andamento. Tente de novo em alguns segundos.");
        }
        if (id.isEmpty()) {
            long segundos = liberadaEm(cidr, p.intervaloSobDemanda())
                    .map(t -> Math.max(1, Duration.between(relogio.instant(), t).toSeconds() + 1))
                    .orElse(1L);
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Esta sub-rede foi atualizada há pouco. Tente de novo em " + segundos + " s.");
        }
        long coletaId = id.get();
        execucao.submit(() -> {
            try {
                c.executarSobDemanda(coletaId, faixa, inicio, fim);
            } catch (RuntimeException e) {
                log.error("Erro inesperado na coleta sob demanda {}", coletaId, e);
            }
        });
        return coletas.buscar(coletaId).orElseThrow().semDetalhes();
    }

    public ColetaResponse coleta(long id) {
        return coletas.buscar(id).map(ColetaResponse::semDetalhes)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Coleta não encontrada."));
    }

    public List<ColetaResponse> recentes() {
        return coletas.recentes(50);
    }

    private String cidr(long subRedeId) {
        return atividades.cidrDaSubRede(subRedeId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Sub-rede não encontrada."));
    }

    private Optional<Instant> liberadaEm(String cidr, Duration intervalo) {
        return coletas.ultimoPedido(cidr).map(u -> u.plus(intervalo)).filter(t -> t.isAfter(relogio.instant()));
    }

    @PreDestroy
    void encerrar() {
        execucao.shutdownNow();
    }
}