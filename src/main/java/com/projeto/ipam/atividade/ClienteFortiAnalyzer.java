package com.projeto.ipam.atividade;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.net.http.HttpClient;

import javax.net.ssl.SSLContext;

import org.springframework.http.HttpHeaders;
import org.springframework.http.client.BufferingClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

/*
 * Cliente do FortiView "Top Sources". A consulta é assíncrona:
 *   add → devolve um tid; get → andamento (percentage) até 100, já com os dados.
 * O resultado só pode ser lido uma vez: os dados são aproveitados da própria
 * resposta que chega a 100%, sem uma segunda leitura.
 */
public class ClienteFortiAnalyzer implements ConsultaTopSources {

    private static final Logger log = LoggerFactory.getLogger(ClienteFortiAnalyzer.class);
    private static final DateTimeFormatter FORMATO = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Pattern NOME_ADOM = Pattern.compile("[A-Za-z0-9_-]{1,64}");
    private static final ParameterizedTypeReference<RespostaRpc> TIPO = new ParameterizedTypeReference<>() {
    };

    private final RestClient http;
    private final String adom;
    private final ZoneId fuso;
    private final int limite;
    private final Duration intervaloAndamento;
    private final Duration tempoMaximo;
    private final AtomicLong ids = new AtomicLong();

    public ClienteFortiAnalyzer(RestClient http, String adom, ZoneId fuso, int limite,
            Duration intervaloAndamento, Duration tempoMaximo) {
        if (adom == null || !NOME_ADOM.matcher(adom).matches()) {
            throw new IllegalArgumentException("Nome de ADOM inválido");
        }
        if (limite < 1 || limite > 1000) {
            throw new IllegalArgumentException("O limite do FortiView vai de 1 a 1000");
        }
        this.http = http;
        this.adom = adom;
        this.fuso = fuso;
        this.limite = limite;
        this.intervaloAndamento = intervaloAndamento;
        this.tempoMaximo = tempoMaximo;
    }

    @Override
    public List<LinhaTopSources> topSources(FaixaIpv4 faixa, Instant inicio, Instant fim) {
        String base = "/fortiview/adom/" + adom + "/top-sources/run";

        Map<String, Object> pedido = new LinkedHashMap<>();
        pedido.put("apiver", 3);
        pedido.put("url", base);
        pedido.put("device", List.of(Map.of("devid", "All_FortiGate")));
        pedido.put("filter", "srcip=" + faixa);
        pedido.put("limit", limite);
        pedido.put("sort-by", List.of(Map.of("field", "sessions", "order", "desc")));
        // O FortiAnalyzer interpreta o horário no fuso dele; o IPAM trabalha em UTC.
        pedido.put("time-range", Map.of("start", local(inicio), "end", local(fim)));

        Resultado criada = chamar("add", pedido);
        if (criada.tid() == null) {
            throw new FalhaFortiAnalyzer("O FortiAnalyzer não devolveu o número da tarefa");
        }
        String tarefa = base + "/" + criada.tid();
        Instant prazo = Instant.now().plus(tempoMaximo);

        while (true) {
            Resultado r = chamar("get", Map.of("apiver", 3, "url", tarefa));
            if (r.percentage() != null && r.percentage() >= 100) {
                return r.data() == null ? List.of() : r.data();
            }
            if (Instant.now().isAfter(prazo)) {
                liberar(tarefa);
                throw new FalhaFortiAnalyzer("Tempo esgotado esperando a consulta de " + faixa);
            }
            dormir(intervaloAndamento);
        }
    }

    private Resultado chamar(String metodo, Map<String, Object> parametros) {
        Map<String, Object> corpo = Map.of(
                "id", ids.incrementAndGet(),
                "jsonrpc", "2.0",
                "method", metodo,
                "params", List.of(parametros));

        RespostaRpc resposta = http.post()
                .uri("/jsonrpc")
                .contentType(MediaType.APPLICATION_JSON)
                .body(corpo)
                .retrieve()
                .body(TIPO);

        if (resposta == null) {
            throw new FalhaFortiAnalyzer("Resposta vazia do FortiAnalyzer");
        }
        if (resposta.error() != null) {
            throw new FalhaFortiAnalyzer("Erro " + resposta.error().code() + ": " + resposta.error().message());
        }
        Resultado r = resposta.result();
        if (r == null) {
            throw new FalhaFortiAnalyzer("Resposta sem resultado do FortiAnalyzer");
        }
        if (r.status() != null && r.status().code() != null && r.status().code() != 0) {
            throw new FalhaFortiAnalyzer("Erro " + r.status().code() + ": " + r.status().message());
        }
        return r;
    }

    // Melhor esforço: libera a tarefa no FortiAnalyzer quando o IPAM desiste dela.
    private void liberar(String tarefa) {
        try {
            chamar("delete", Map.of("apiver", 3, "url", tarefa));
        } catch (RuntimeException e) {
            log.debug("Não foi possível liberar a tarefa: {}", e.getMessage());
        }
    }

    private String local(Instant instante) {
        return FORMATO.format(instante.atZone(fuso));
    }

    private static void dormir(Duration tempo) {
        try {
            Thread.sleep(tempo);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new FalhaFortiAnalyzer("Consulta interrompida", e);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record RespostaRpc(Resultado result, ErroRpc error) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Resultado(Long tid, Double percentage, List<LinhaTopSources> data, StatusRpc status) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record StatusRpc(Integer code, String message) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ErroRpc(Integer code, String message) {
    }
        /*
     * Monta o cliente HTTP. Configuração e testes usam o mesmo método, então o
     * teste cobre exatamente o que vai para produção.
     * tls == null só nos testes (servidor falso em http://127.0.0.1).
     */
    public static RestClient criarHttp(String url, SSLContext tls, String chave, Duration timeout) {
        HttpClient.Builder jdk = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(timeout)
                // Sem redirecionamento: o cabeçalho com a chave nunca vai para outro host.
                .followRedirects(HttpClient.Redirect.NEVER);
        if (tls != null) {
            jdk.sslContext(tls);
        }
        JdkClientHttpRequestFactory fabrica = new JdkClientHttpRequestFactory(jdk.build());
        fabrica.setReadTimeout(timeout);

        return RestClient.builder()
                // Corpo montado em memória: o pedido sai com Content-Length.
                // Sem isso o JDK envia em "chunked" e o servidor web do FortiAnalyzer responde 400.
                .requestFactory(new BufferingClientHttpRequestFactory(fabrica))
                .baseUrl(url)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + chave)
                .build();
    }
}