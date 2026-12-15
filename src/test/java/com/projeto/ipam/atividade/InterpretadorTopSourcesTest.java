package com.projeto.ipam.atividade;

import java.util.List;
import java.util.stream.IntStream;

import static com.projeto.ipam.atividade.InterpretadorTopSources.interpretar;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class InterpretadorTopSourcesTest {

    private static LinhaTopSources linha(String ip, String hostname, String macs, String fortigate) {
        return new LinhaTopSources(ip, hostname, macs, fortigate, "port5", 42L);
    }

    @Test
    void interpretaUmaLinhaCompleta() {
        AtividadeObservada o = interpretar(linha("10.0.1.5", "pc-financeiro.acocearense.com",
                "00:11:22:AA:BB:CC,Windows PC", "FG100FTK00000001")).orElseThrow();

        assertThat(o.endereco()).isEqualTo("10.0.1.5");
        assertThat(o.hostname()).isEqualTo("pc-financeiro.acocearense.com");
        assertThat(o.macs()).hasSize(1);
        assertThat(o.macs().get(0)).isEqualToIgnoringCase("00:11:22:aa:bb:cc");
        assertThat(o.tiposDispositivo()).containsExactly("Windows PC");
        assertThat(o.fortigates()).containsExactly("FG100FTK00000001");
        assertThat(o.interfaceOrigem()).isEqualTo("port5");
        assertThat(o.sessoes()).isEqualTo(42);
    }

    @Test
    void hostnameQueEhOProprioIpEhDescartado() {
        assertThat(interpretar(linha("10.0.1.5", "10.0.1.5", null, null)).orElseThrow().hostname()).isNull();
        assertThat(interpretar(linha("10.0.1.5", "10.0.1.9", null, null)).orElseThrow().hostname()).isNull();
    }

    @Test
    void variosMacsSaoSeparadosEParesInvalidosIgnorados() {
        AtividadeObservada o = interpretar(linha("10.0.1.5", null,
                "00:11:22:33:44:55,Router|zz:zz,Lixo|66:77:88:99:AA:BB,Android Phone", null)).orElseThrow();

        assertThat(o.macs()).hasSize(2);
        assertThat(o.tiposDispositivo()).containsExactly("Router", "Android Phone");
    }

    @Test
    void variosFortigatesSaoAceitosENomesEstranhosDescartados() {
        AtividadeObservada o = interpretar(linha("10.0.1.5", null, null,
                "FG100FTK00000001,FG100FTK00000002,<script>,FG100FTK00000001")).orElseThrow();

        assertThat(o.fortigates()).containsExactly("FG100FTK00000001", "FG100FTK00000002");
    }

    @Test
    void ipInvalidoDescartaALinha() {
        assertThat(interpretar(linha("999.1.1.1", null, null, null))).isEmpty();
        assertThat(interpretar(linha("10.0.1.0/24", null, null, null))).isEmpty();
        assertThat(interpretar(linha(null, null, null, null))).isEmpty();
    }

    @Test
    void textoVindoDaRedeEhSaneado() {
        AtividadeObservada o = interpretar(linha("10.0.1.5", "pc\u0007-x\n" + "a".repeat(300), null, null))
                .orElseThrow();

        assertThat(o.hostname()).doesNotContain("\u0007", "\n").startsWith("pc-x").hasSize(255);
    }

    @Test
    void camposVaziosViramAusentes() {
        AtividadeObservada o = interpretar(new LinhaTopSources("10.0.1.5", "", "", "", "  ", null)).orElseThrow();

        assertThat(o.hostname()).isNull();
        assertThat(o.macs()).isEmpty();
        assertThat(o.fortigates()).isEmpty();
        assertThat(o.interfaceOrigem()).isNull();
        assertThat(o.sessoes()).isZero();
    }

    @Test
    void linhasDoMesmoIpSaoConsolidadas() {
        List<AtividadeObservada> r = InterpretadorTopSources.consolidar(List.of(
                new AtividadeObservada("10.0.1.5", List.of("FG1"), "port5", null,
                        List.of("00:11:22:33:44:55"), List.of("Router"), 30),
                new AtividadeObservada("10.0.1.6", List.of("FG1"), "port5", null, List.of(), List.of(), 7),
                new AtividadeObservada("10.0.1.5", List.of("FG2"), "port9", "pc-a",
                        List.of("00:11:22:33:44:55", "66:77:88:99:aa:bb"), List.of("Router"), 12)));

        assertThat(r).extracting(AtividadeObservada::endereco).containsExactly("10.0.1.5", "10.0.1.6");
        AtividadeObservada o = r.get(0);
        assertThat(o.sessoes()).isEqualTo(42);
        assertThat(o.fortigates()).containsExactly("FG1", "FG2");
        assertThat(o.interfaceOrigem()).isEqualTo("port5"); // da linha mais ativa
        assertThat(o.hostname()).isEqualTo("pc-a"); // primeiro nome conhecido
        assertThat(o.macs()).hasSize(2);
        assertThat(o.tiposDispositivo()).containsExactly("Router");
    }

    @Test
    void listasConsolidadasTemTamanhoLimitado() {
        List<AtividadeObservada> linhas = IntStream.range(0, 50)
                .mapToObj(i -> new AtividadeObservada("10.0.1.5", List.of("FG" + i), null, null,
                        List.of(), List.of(), 1))
                .toList();

        assertThat(InterpretadorTopSources.consolidar(linhas).get(0).fortigates()).hasSize(20);
    }

}