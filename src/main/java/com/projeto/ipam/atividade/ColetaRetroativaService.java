package com.projeto.ipam.atividade;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import jakarta.annotation.PreDestroy;

/*
 * Coleta dias passados, uma janela de 24 h por vez, do mais antigo para o mais recente.
 * Uma janela por dia mantém a precisão do "visto por último": com uma janela única,
 * todo IP visto nos últimos dias pareceria visto agora.
 */
@Service
public class ColetaRetroativaService {

    private static final Logger log = LoggerFactory.getLogger(ColetaRetroativaService.class);
    static final int MAXIMO_DIAS = 30;

    private final ObjectProvider<ColetorAtividade> coletor;
    private final RegistroColetaRepository coletas;
    private final Clock relogio = Clock.systemUTC();
    private final ExecutorService execucao = Executors.newVirtualThreadPerTaskExecutor();
    // Uma retroativa por vez neste processo; o índice único cobre outras
    // instâncias.
    private final AtomicBoolean emExecucao = new AtomicBoolean(false);

    public ColetaRetroativaService(ObjectProvider<ColetorAtividade> coletor, RegistroColetaRepository coletas) {
        this.coletor = coletor;
        this.coletas = coletas;
    }

    public ColetaRetroativaResponse iniciar(int dias, String usuario) {
        ColetorAtividade c = coletor.getIfAvailable();
        if (c == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "A coleta do FortiAnalyzer está desligada.");
        }
        if (dias < 1 || dias > MAXIMO_DIAS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Informe de 1 a " + MAXIMO_DIAS + " dias.");
        }
        if (!emExecucao.compareAndSet(false, true)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Já existe uma coleta retroativa em andamento.");
        }

        // Termina na última hora cheia: dali em diante, a coleta de hora em hora cobre.
        Instant fim = relogio.instant().truncatedTo(ChronoUnit.HOURS);
        Instant inicio = fim.minus(dias, ChronoUnit.DAYS);

        execucao.submit(() -> {
            try {
                for (int d = dias; d >= 1; d--) {
                    Instant inicioJanela = fim.minus(d, ChronoUnit.DAYS);
                    Instant fimJanela = inicioJanela.plus(1, ChronoUnit.DAYS);
                    coletas.encerrarInterrompidas(ColetorAtividade.SEM_SINAL);
                    var id = coletas.iniciarRetroativa(usuario, inicioJanela, fimJanela);
                    if (id.isEmpty()) {
                        log.warn("Coleta retroativa interrompida: outra janela retroativa já está em andamento");
                        return;
                    }
                    ResumoColeta r = c.executarRetroativa(id.get(), inicioJanela, fimJanela);
                    log.info("Coleta retroativa {} ({} de {}): {}, {} consultas, {} IPs, {} descobertos",
                            r.id(), dias - d + 1, dias, r.situacao(), r.consultas(),
                            r.ipsRegistrados(), r.ipsDescobertos());
                }
            } catch (RuntimeException e) {
                log.error("Erro inesperado na coleta retroativa", e);
            } finally {
                emExecucao.set(false);
            }
        });
        return new ColetaRetroativaResponse(dias, inicio, fim);
    }

    @PreDestroy
    void encerrar() {
        execucao.shutdownNow();
    }
}