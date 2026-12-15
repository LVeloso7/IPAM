package com.projeto.ipam.atividade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import com.sun.net.httpserver.HttpServer;

class ClienteFortiAnalyzerTest {

    private static final Instant INICIO = Instant.parse("2026-12-14T10:00:00Z");
    private static final Instant FIM = Instant.parse("2026-12-14T11:00:00Z");
    private static final String EM_ANDAMENTO = "{\"id\":9,\"jsonrpc\":\"2.0\",\"result\":{\"percentage\":50,\"status\":{\"code\":0}}}";

    private HttpServer servidor;
    private final List<String> corpos = new CopyOnWriteArrayList<>();
    private final List<String> autorizacoes = new CopyOnWriteArrayList<>();
    private final Deque<String> respostas = new ConcurrentLinkedDeque<>();
    private final List<String> transferencias = new CopyOnWriteArrayList<>();
    private final List<String> tamanhos = new CopyOnWriteArrayList<>();

    @BeforeEach
    void iniciar() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        servidor.createContext("/jsonrpc", troca -> {
            corpos.add(new String(troca.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            autorizacoes.add(troca.getRequestHeaders().getFirst("Authorization"));
            transferencias.add(String.valueOf(troca.getRequestHeaders().getFirst("Transfer-Encoding")));
            tamanhos.add(String.valueOf(troca.getRequestHeaders().getFirst("Content-Length")));
            String r = respostas.isEmpty() ? EM_ANDAMENTO : respostas.poll();
            byte[] bytes = r.getBytes(StandardCharsets.UTF_8);
            troca.getResponseHeaders().set("Content-Type", "application/json");
            troca.sendResponseHeaders(200, bytes.length);
            try (OutputStream saida = troca.getResponseBody()) {
                saida.write(bytes);
            }
        });
        servidor.start();
    }

    @AfterEach
    void parar() {
        servidor.stop(0);
    }

    private ClienteFortiAnalyzer cliente(Duration tempoMaximo) {
        RestClient http = ClienteFortiAnalyzer.criarHttp(
                "http://127.0.0.1:" + servidor.getAddress().getPort(), null, "chave-de-teste", Duration.ofSeconds(5));
        return new ClienteFortiAnalyzer(http, "root", ZoneId.of("America/Buenos_Aires"), 1000,
                Duration.ofMillis(10), tempoMaximo);
    }

    @Test
    void acompanhaOAndamentoEDevolveAsLinhas() {
        respostas.add("{\"id\":1,\"jsonrpc\":\"2.0\",\"result\":{\"tid\":77}}");
        respostas.add(EM_ANDAMENTO);
        respostas.add("""
                {"id":3,"jsonrpc":"2.0","result":{"percentage":100,"status":{"code":0,"message":"succeeded"},
                 "data":[{"srcip":"10.0.1.5","srcip_hostname":"pc-a","sessions":12,"f_user":"fulano"}]}}
                """);

        List<LinhaTopSources> linhas = cliente(Duration.ofSeconds(5))
                .topSources(FaixaIpv4.de("10.0.0.0/8"), INICIO, FIM);

        assertThat(linhas).singleElement().satisfies(l -> {
            assertThat(l.srcip()).isEqualTo("10.0.1.5");
            assertThat(l.srcipHostname()).isEqualTo("pc-a");
            assertThat(l.sessions()).isEqualTo(12);
        });
        assertThat(corpos).hasSize(3);
        // 10:00 UTC = 07:00 em Buenos Aires (UTC−3), o fuso do FortiAnalyzer.
        assertThat(corpos.get(0)).contains("\"method\":\"add\"", "/fortiview/adom/root/top-sources/run",
                "\"filter\":\"srcip=10.0.0.0/8\"", "\"limit\":1000",
                "\"start\":\"2026-12-14 07:00:00\"", "\"end\":\"2026-12-14 08:00:00\"");
        assertThat(corpos.get(2)).contains("\"method\":\"get\"", "top-sources/run/77");
        assertThat(autorizacoes).containsOnly("Bearer chave-de-teste");
    }

    @Test
    void erroDoJsonRpcViraFalha() {
        respostas.add("{\"id\":1,\"jsonrpc\":\"2.0\",\"error\":{\"code\":-32602,\"message\":\"Invalid params\"}}");

        assertThatThrownBy(() -> cliente(Duration.ofSeconds(5)).topSources(FaixaIpv4.de("10.0.0.0/8"), INICIO, FIM))
                .isInstanceOf(FalhaFortiAnalyzer.class)
                .hasMessageContaining("Invalid params");
    }

    @Test
    void tempoEsgotadoLiberaATarefa() {
        respostas.add("{\"id\":1,\"jsonrpc\":\"2.0\",\"result\":{\"tid\":78}}");

        assertThatThrownBy(() -> cliente(Duration.ofMillis(100)).topSources(FaixaIpv4.de("10.0.0.0/8"), INICIO, FIM))
                .isInstanceOf(FalhaFortiAnalyzer.class)
                .hasMessageContaining("Tempo esgotado");
        assertThat(corpos.get(corpos.size() - 1)).contains("\"method\":\"delete\"", "top-sources/run/78");
    }

    @Test
    void enviaOTamanhoDoCorpoEmVezDePedacos() {
        respostas.add("{\"id\":1,\"jsonrpc\":\"2.0\",\"error\":{\"code\":1,\"message\":\"x\"}}");
        try {
            cliente(Duration.ofSeconds(5)).topSources(FaixaIpv4.de("10.0.0.0/8"), INICIO, FIM);
        } catch (FalhaFortiAnalyzer esperado) {
            // Aqui só interessa como o pedido foi enviado.
        }

        assertThat(transferencias).containsOnly("null"); // nada de "chunked"
        assertThat(tamanhos).noneMatch("null"::equals); // Content-Length presente
    }
}