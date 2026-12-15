package com.projeto.ipam.atividade;

import java.nio.file.Path;
import java.time.Clock;
import java.time.ZoneId;
import java.util.List;

import javax.net.ssl.SSLContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "ipam.fortianalyzer", name = "habilitado", havingValue = "true")
@EnableConfigurationProperties(FortiAnalyzerProperties.class)
@EnableScheduling
public class FortiAnalyzerConfig {

    private static final Logger log = LoggerFactory.getLogger(FortiAnalyzerConfig.class);

    @Bean
    ClienteFortiAnalyzer clienteFortiAnalyzer(FortiAnalyzerProperties p) {
        String url = exigir(p.url(), "url");
        if (!url.startsWith("https://")) {
            throw new IllegalStateException("ipam.fortianalyzer.url precisa usar https://");
        }
        SSLContext tls = CredenciaisFortiAnalyzer.contextoTls(Path.of(exigir(p.certificadoCa(), "certificado-ca")));
        String chave = CredenciaisFortiAnalyzer.lerChave(Path.of(exigir(p.arquivoChave(), "arquivo-chave")));
        RestClient http = ClienteFortiAnalyzer.criarHttp(url, tls, chave, p.timeoutHttp());

        log.info("Coleta do FortiAnalyzer habilitada (ADOM {}, faixas {})", p.adom(), p.faixas());
        return new ClienteFortiAnalyzer(http, p.adom(), ZoneId.of(p.fuso()), p.limite(),
                p.intervaloAndamento(), p.tempoMaximoConsulta());
    }

    @Bean
    ColetorAtividade coletorAtividade(ClienteFortiAnalyzer cliente, AtividadeRepository atividades,
            RegistroColetaRepository coletas, FortiAnalyzerProperties p) {
        List<FaixaIpv4> faixas = p.faixas().stream().map(FaixaIpv4::de).toList();
        return new ColetorAtividade(cliente, atividades, coletas, new ParametrosColeta(
                faixas, p.limite(), p.maximoConsultas(), p.tentativas(), p.esperaEntreTentativas(),
                p.maximoConsultasSobDemanda(), p.janelaSobDemanda(), p.intervaloSobDemanda()));
    }

    @Bean
    AgendadorColeta agendadorColeta(ColetorAtividade coletor, FortiAnalyzerProperties p) {
        return new AgendadorColeta(coletor, Clock.systemUTC(), p.coletarAoIniciar());
    }

    private static String exigir(String valor, String nome) {
        if (valor == null || valor.isBlank()) {
            throw new IllegalStateException("Defina ipam.fortianalyzer." + nome);
        }
        return valor;
    }
}