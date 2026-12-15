package com.projeto.ipam.atividade;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("ipam.fortianalyzer")
public record FortiAnalyzerProperties(
                boolean habilitado,
                String url,
                @DefaultValue("root") String adom,
                String arquivoChave,
                String certificadoCa,
                @DefaultValue("America/Buenos_Aires") String fuso,
                @DefaultValue({ "10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16" }) List<String> faixas,
                @DefaultValue("1000") int limite,
                @DefaultValue("200") int maximoConsultas,
                @DefaultValue("3") int tentativas,
                @DefaultValue("15s") Duration esperaEntreTentativas,
                @DefaultValue("2s") Duration intervaloAndamento,
                @DefaultValue("1m") Duration tempoMaximoConsulta,
                @DefaultValue("30s") Duration timeoutHttp,
                @DefaultValue("20") int maximoConsultasSobDemanda,
                @DefaultValue("2h") Duration janelaSobDemanda,
                @DefaultValue("1m") Duration intervaloSobDemanda,
                boolean coletarAoIniciar) {
}