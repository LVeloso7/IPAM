package com.projeto.ipam.atividade;

import java.time.Clock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;

public class AgendadorColeta {

    private static final Logger log = LoggerFactory.getLogger(AgendadorColeta.class);

    private final ColetorAtividade coletor;
    private final Clock relogio;
    private final boolean coletarAoIniciar;

    public AgendadorColeta(ColetorAtividade coletor, Clock relogio, boolean coletarAoIniciar) {
        this.coletor = coletor;
        this.relogio = relogio;
        this.coletarAoIniciar = coletarAoIniciar;
    }

    // Minuto 7: fora do minuto cheio (quando muita coisa roda) e dá tempo de os logs chegarem.
    @Scheduled(cron = "${ipam.fortianalyzer.cron:0 7 * * * *}", zone = "UTC")
    public void coletaDeHoraEmHora() {
        executar();
    }

    // Só no desenvolvimento: uma coleta logo ao subir, sem esperar o minuto 7.
    @EventListener(ApplicationReadyEvent.class)
    public void aoIniciar() {
        if (coletarAoIniciar) {
            Thread.ofVirtual().name("coleta-inicial").start(this::executar);
        }
    }

    private void executar() {
        try {
            coletor.coletarAgendada(relogio.instant()).ifPresentOrElse(
                    r -> log.info("Coleta {} {}: {} consultas, {} IPs recebidos, {} registrados, "
                            + "{} descobertos, {} expirados",
                            r.id(), r.situacao(), r.consultas(), r.ipsRecebidos(), r.ipsRegistrados(),
                            r.ipsDescobertos(), r.ipsExpirados()),
                    () -> log.info("Coleta agendada ignorada: outra já está em andamento"));
        } catch (RuntimeException e) {
            log.error("Erro inesperado na coleta agendada", e);
        }
    }
}
