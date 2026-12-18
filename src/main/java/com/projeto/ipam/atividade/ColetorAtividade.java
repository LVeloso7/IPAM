package com.projeto.ipam.atividade;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/*
 * Coleta a atividade de uma janela e divide as faixas cuja resposta veio cortada.
 * As chamadas HTTP ficam FORA de transação: uma consulta lenta ao FortiAnalyzer
 * não pode segurar uma conexão do banco aberta.
 */
public class ColetorAtividade {

    private static final Logger log = LoggerFactory.getLogger(ColetorAtividade.class);

    /*
     * Sem sinal há 10 min = coleta morta. Precisa ser maior que o pior caso de
     * uma consulta: 3 tentativas × 1 min + 2 esperas de 15 s ≈ 3,5 min.
     */
    static final Duration SEM_SINAL = Duration.ofMinutes(10);

    private final ConsultaTopSources fortiAnalyzer;
    private final AtividadeRepository atividades;
    private final RegistroColetaRepository coletas;
    private final ParametrosColeta parametros;

    public ColetorAtividade(ConsultaTopSources fortiAnalyzer, AtividadeRepository atividades,
            RegistroColetaRepository coletas, ParametrosColeta parametros) {
        this.fortiAnalyzer = fortiAnalyzer;
        this.atividades = atividades;
        this.coletas = coletas;
        this.parametros = parametros;
    }

    public ParametrosColeta parametros() {
        return parametros;
    }

    /**
     * Coleta a hora cheia anterior a "agora". Vazio se outra coleta agendada
     * estiver em andamento.
     */
    public Optional<ResumoColeta> coletarAgendada(Instant agora) {
        Instant fim = agora.truncatedTo(ChronoUnit.HOURS);
        Instant inicio = fim.minus(1, ChronoUnit.HOURS);

        int interrompidas = coletas.encerrarInterrompidas(SEM_SINAL);
        if (interrompidas > 0) {
            log.warn("{} coleta(s) interrompida(s) marcada(s) como falha", interrompidas);
        }
        // Só a coleta agendada expira descobertos: ela é a que cobre todas as faixas.
        return coletas.iniciarAgendada(inicio, fim)
                .map(id -> executar(id, parametros.faixas(), inicio, fim, parametros.maximoConsultas(), true));
    }

    /**
     * Executa uma coleta sob demanda já registrada (o registro garante as regras de
     * frequência).
     */
    public ResumoColeta executarSobDemanda(long id, FaixaIpv4 faixa, Instant inicio, Instant fim) {
        return executar(id, List.of(faixa), inicio, fim, parametros.maximoConsultasSobDemanda(), false);
    }

    /** Uma janela da coleta retroativa: todas as faixas, sem expirar ninguém. */
    public ResumoColeta executarRetroativa(long id, Instant inicio, Instant fim) {
        return executar(id, parametros.faixas(), inicio, fim, parametros.maximoConsultas(), false);
    }

    private ResumoColeta executar(long id, List<FaixaIpv4> faixas, Instant inicio, Instant fim,
            int maximoConsultas, boolean expirarDescobertos) {
        Deque<FaixaIpv4> pendentes = new ArrayDeque<>(faixas);
        int consultas = 0;
        int recebidos = 0;
        int registrados = 0;
        int descobertos = 0;
        int expirados = 0;
        try {
            while (!pendentes.isEmpty()) {
                if (consultas >= maximoConsultas) {
                    throw new FalhaFortiAnalyzer("Limite de " + maximoConsultas
                            + " consultas atingido. Revise as faixas ou o limite.");
                }
                FaixaIpv4 faixa = pendentes.poll();
                long inicioConsulta = System.nanoTime();
                List<LinhaTopSources> linhas = consultarComTentativas(faixa, inicio, fim);
                long ms = (System.nanoTime() - inicioConsulta) / 1_000_000;
                consultas++;

                // Resposta no limite está cortada: descarta e consulta as duas metades.
                if (linhas.size() >= parametros.limite() && faixa.podeDividir()) {
                    log.info("Coleta {}, consulta {}: {} atingiu o limite em {} ms; dividindo",
                            id, consultas, faixa, ms);
                    pendentes.addAll(faixa.dividir());
                    coletas.sinalizar(id, consultas, recebidos, registrados);
                    continue;
                }

                // O FortiView separa o mesmo IP em várias linhas: consolida antes de gravar.
                List<AtividadeObservada> observacoes = InterpretadorTopSources.consolidar(
                        linhas.stream()
                                .map(InterpretadorTopSources::interpretar)
                                .flatMap(Optional::stream)
                                .toList());
                recebidos += observacoes.size(); // IPs distintos e válidos, não linhas
                registrados += atividades.registrar(observacoes, inicio, fim);

                // Só a faixa e as contagens: nenhum IP vai para o log.
                log.info("Coleta {}, consulta {}: {} → {} IPs em {} ms",
                        id, consultas, faixa, observacoes.size(), ms);
                coletas.sinalizar(id, consultas, recebidos, registrados);
            }

            // Os IPs vistos entram no cadastro da sub-rede (ocupação real).
            descobertos = atividades.descobrirNovos();
            if (expirarDescobertos) {
                expirados = atividades.expirarDescobertos();
            }
        } catch (RuntimeException e) {
            String erro = mensagem(e);
            coletas.encerrar(id, "FALHOU", consultas, recebidos, registrados, descobertos, expirados, erro);
            log.warn("Coleta {} falhou depois de {} consultas: {}", id, consultas, erro);
            return new ResumoColeta(id, "FALHOU", consultas, recebidos, registrados, descobertos, expirados, erro);
        }
        coletas.encerrar(id, "CONCLUIDA", consultas, recebidos, registrados, descobertos, expirados, null);
        return new ResumoColeta(id, "CONCLUIDA", consultas, recebidos, registrados, descobertos, expirados, null);
    }

    private List<LinhaTopSources> consultarComTentativas(FaixaIpv4 faixa, Instant inicio, Instant fim) {
        for (int tentativa = 1;; tentativa++) {
            try {
                return fortiAnalyzer.topSources(faixa, inicio, fim);
            } catch (RuntimeException e) {
                if (tentativa >= parametros.tentativas()) {
                    throw e;
                }
                log.warn("Consulta de {} falhou (tentativa {}/{}): {}",
                        faixa, tentativa, parametros.tentativas(), e.getMessage());
                dormir(parametros.esperaEntreTentativas());
            }
        }
    }

    // A mensagem vai para o banco: sem caracteres de controle e com tamanho
    // limitado.
    private static String mensagem(RuntimeException e) {
        String texto = e.getClass().getSimpleName() + ": " + Objects.toString(e.getMessage(), "");
        texto = texto.replaceAll("\\p{Cntrl}", " ");
        return texto.length() > 500 ? texto.substring(0, 500) : texto;
    }

    private static void dormir(Duration tempo) {
        try {
            Thread.sleep(tempo);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new FalhaFortiAnalyzer("Coleta interrompida", e);
        }
    }
}
