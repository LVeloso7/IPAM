package com.projeto.ipam.atividade;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.projeto.ipam.TesteIntegracao;

class ColetorAtividadeTest extends TesteIntegracao {

    private static final Instant AGORA = Instant.parse("2026-12-14T11:07:30Z");

    @Autowired
    private AtividadeRepository atividades;

    @Autowired
    private RegistroColetaRepository coletas;

    private final List<String> consultadas = new ArrayList<>();

    @BeforeEach
    void rede() {
        subRede(vrf("Global"), dominio("A"), "10.0.1.0/24");
    }

    // Limite 3 (no lugar de 1000) para os exemplos ficarem pequenos; 2 tentativas,
    // sem espera.
    private ColetorAtividade coletor(ConsultaTopSources fortiAnalyzer, int maximoConsultas) {
        return new ColetorAtividade(fortiAnalyzer, atividades, coletas, new ParametrosColeta(
                List.of(FaixaIpv4.de("10.0.0.0/8")), 3, maximoConsultas, 2, Duration.ZERO,
                20, Duration.ofHours(2), Duration.ofMinutes(1)));
    }

    private static List<LinhaTopSources> linhas(String... ips) {
        return Arrays.stream(ips)
                .map(ip -> new LinhaTopSources(ip, null, null, "FG100FTK00000001", "port5", 5L))
                .toList();
    }

    private Map<String, Object> ultimaColeta() {
        return jdbc.queryForMap("SELECT * FROM coleta_atividade ORDER BY id DESC LIMIT 1");
    }

    @Test
    void divideAFaixaQuandoARespostaVemCortada() {
        ResumoColeta r = coletor((faixa, inicio, fim) -> {
            consultadas.add(faixa.toString());
            return switch (faixa.toString()) {
                case "10.0.0.0/8" -> linhas("10.0.1.5", "10.0.1.6", "10.200.0.1"); // no limite: cortada
                case "10.0.0.0/9" -> linhas("10.0.1.5", "10.0.1.6");
                default -> List.of();
            };
        }, 50).coletarAgendada(AGORA).orElseThrow();

        assertThat(consultadas).containsExactly("10.0.0.0/8", "10.0.0.0/9", "10.128.0.0/9");
        assertThat(r.situacao()).isEqualTo("CONCLUIDA");
        assertThat(r.consultas()).isEqualTo(3);
        assertThat(r.ipsRecebidos()).isEqualTo(2); // a resposta cortada não conta
        assertThat(r.ipsRegistrados()).isEqualTo(2);
    }

    @Test
    void coletaAHoraCheiaAnterior() {
        List<Instant> janela = new ArrayList<>();
        coletor((faixa, inicio, fim) -> {
            janela.addAll(List.of(inicio, fim));
            return List.of();
        }, 50).coletarAgendada(AGORA);

        assertThat(janela).containsExactly(Instant.parse("2026-12-14T10:00:00Z"),
                Instant.parse("2026-12-14T11:00:00Z"));
        assertThat(((OffsetDateTime) jdbc.queryForObject(
                "SELECT janela_inicio FROM coleta_atividade", OffsetDateTime.class)).toInstant())
                .isEqualTo(Instant.parse("2026-12-14T10:00:00Z"));
    }

    @Test
    void registraAColetaNoBanco() {
        coletor((faixa, inicio, fim) -> linhas("10.0.1.5", "8.8.8.8"), 50).coletarAgendada(AGORA);

        Map<String, Object> c = ultimaColeta();
        assertThat(c.get("situacao")).isEqualTo("CONCLUIDA");
        assertThat(c.get("consultas")).isEqualTo(1);
        assertThat(c.get("ips_recebidos")).isEqualTo(2);
        assertThat(c.get("ips_registrados")).isEqualTo(1); // 8.8.8.8 não está em sub-rede cadastrada
        assertThat(c.get("concluida_em")).isNotNull();
        assertThat(c.get("erro")).isNull();
    }

    @Test
    void tentaDeNovoAntesDeDesistir() {
        AtomicInteger chamadas = new AtomicInteger();
        ResumoColeta r = coletor((faixa, inicio, fim) -> {
            if (chamadas.incrementAndGet() == 1) {
                throw new FalhaFortiAnalyzer("instável");
            }
            return linhas("10.0.1.5");
        }, 50).coletarAgendada(AGORA).orElseThrow();

        assertThat(chamadas).hasValue(2);
        assertThat(r.situacao()).isEqualTo("CONCLUIDA");
    }

    @Test
    void falhaFicaRegistradaComAMensagem() {
        AtomicInteger chamadas = new AtomicInteger();
        ResumoColeta r = coletor((faixa, inicio, fim) -> {
            chamadas.incrementAndGet();
            throw new FalhaFortiAnalyzer("FortiAnalyzer fora do ar");
        }, 50).coletarAgendada(AGORA).orElseThrow();

        assertThat(chamadas).hasValue(2);
        assertThat(r.situacao()).isEqualTo("FALHOU");
        assertThat((String) ultimaColeta().get("erro")).contains("FortiAnalyzer fora do ar");
    }

    @Test
    void limiteDeConsultasProtegeOFortiAnalyzer() {
        // Sempre "cortada": sem o teto, a divisão continuaria por muito tempo.
        ResumoColeta r = coletor((faixa, inicio, fim) -> linhas("10.0.1.1", "10.0.1.2", "10.0.1.3"), 5)
                .coletarAgendada(AGORA).orElseThrow();

        assertThat(r.situacao()).isEqualTo("FALHOU");
        assertThat(r.consultas()).isEqualTo(5);
        assertThat(r.erro()).containsIgnoringCase("limite");
    }

    @Test
    void naoRodaDuasColetasAgendadasAoMesmoTempo() {
        jdbc.update("""
                INSERT INTO coleta_atividade (origem, janela_inicio, janela_fim, situacao)
                VALUES ('AGENDADA', now() - interval '1 hour', now(), 'EM_ANDAMENTO')
                """);

        assertThat(coletor((faixa, inicio, fim) -> {
            consultadas.add(faixa.toString());
            return List.of();
        }, 50).coletarAgendada(AGORA)).isEmpty();
        assertThat(consultadas).isEmpty();
    }

    @Test
    void coletaInterrompidaAntigaEhEncerrada() {
        jdbc.update("""
                INSERT INTO coleta_atividade (origem, janela_inicio, janela_fim, iniciada_em, ultimo_sinal, situacao)
                VALUES ('AGENDADA', now() - interval '4 hours', now() - interval '3 hours',
                        now() - interval '3 hours', now() - interval '3 hours', 'EM_ANDAMENTO')
                """);

        ResumoColeta r = coletor((faixa, inicio, fim) -> List.of(), 50).coletarAgendada(AGORA).orElseThrow();

        assertThat(r.situacao()).isEqualTo("CONCLUIDA");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM coleta_atividade WHERE situacao = 'FALHOU' AND erro LIKE 'Interrompida%'
                """, Long.class)).isEqualTo(1);
    }

    @Test
    void linhasDoMesmoIpViramUmRegistroComAsSessoesSomadas() {
        ResumoColeta r = coletor((faixa, inicio, fim) -> linhas("10.0.1.5", "10.0.1.5"), 50)
                .coletarAgendada(AGORA).orElseThrow();

        assertThat(r.ipsRecebidos()).isEqualTo(1);
        assertThat(r.ipsRegistrados()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT sessoes FROM atividade_ip", Long.class)).isEqualTo(10);
    }

    @Test
    void coletaLongaComSinalRecenteNaoEhEncerrada() {
        jdbc.update("""
                INSERT INTO coleta_atividade (origem, janela_inicio, janela_fim, iniciada_em, ultimo_sinal, situacao)
                VALUES ('AGENDADA', now() - interval '4 hours', now() - interval '3 hours',
                        now() - interval '3 hours', now() - interval '1 minute', 'EM_ANDAMENTO')
                """);

        assertThat(coletor((faixa, inicio, fim) -> List.of(), 50).coletarAgendada(AGORA)).isEmpty();
        assertThat(jdbc.queryForObject(
                "SELECT situacao FROM coleta_atividade", String.class)).isEqualTo("EM_ANDAMENTO");
    }

}