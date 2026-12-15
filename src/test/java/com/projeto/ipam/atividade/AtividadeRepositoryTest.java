package com.projeto.ipam.atividade;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.projeto.ipam.TesteIntegracao;

class AtividadeRepositoryTest extends TesteIntegracao {

    private static final Instant H10 = Instant.parse("2026-12-14T10:00:00Z");
    private static final Instant H11 = Instant.parse("2026-12-14T11:00:00Z");
    private static final Instant H12 = Instant.parse("2026-12-14T12:00:00Z");

    @Autowired
    private AtividadeRepository repository;

    @BeforeEach
    void rede() {
        subRede(vrf("Global"), dominio("A"), "10.0.1.0/24");
    }

    private static AtividadeObservada visto(String ip, String hostname, String... macs) {
        return new AtividadeObservada(ip, List.of("FG100FTK00000001"), "port5", hostname,
                List.of(macs), List.of(), 10);
    }

    private OffsetDateTime coluna(String coluna) {
        return jdbc.queryForObject("SELECT " + coluna + " FROM atividade_ip WHERE endereco = '10.0.1.5'",
                OffsetDateTime.class);
    }

    @Test
    void descartaIpsForaDasSubRedesCadastradas() {
        int registrados = repository.registrar(List.of(
                visto("10.0.1.5", null), visto("8.8.8.8", null), visto("10.9.9.9", null)), H10, H11);

        assertThat(registrados).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM atividade_ip", Long.class)).isEqualTo(1);
    }

    @Test
    void primeiroVistoSoRecuaEUltimoVistoSoAvanca() {
        repository.registrar(List.of(visto("10.0.1.5", "pc-a")), H11, H12);
        // Janela mais antiga processada depois (atraso ou reprocessamento).
        repository.registrar(List.of(visto("10.0.1.5", "pc-a")), H10, H11);

        assertThat(coluna("primeiro_visto").toInstant()).isEqualTo(H10);
        assertThat(coluna("ultimo_visto").toInstant()).isEqualTo(H12);
    }

    @Test
    void observacaoAntigaNaoSobrescreveDetalhesRecentes() {
        repository.registrar(List.of(visto("10.0.1.5", "pc-novo")), H11, H12);
        repository.registrar(List.of(visto("10.0.1.5", "pc-velho")), H10, H11);

        assertThat(jdbc.queryForObject("SELECT hostname FROM atividade_ip", String.class)).isEqualTo("pc-novo");
    }

    @Test
    void hostnameEMacsAusentesNaoApagamOsConhecidos() {
        repository.registrar(List.of(visto("10.0.1.5", "pc-a", "00:11:22:33:44:55")), H10, H11);
        repository.registrar(List.of(visto("10.0.1.5", null)), H11, H12);

        assertThat(jdbc.queryForObject("SELECT hostname FROM atividade_ip", String.class)).isEqualTo("pc-a");
        assertThat(jdbc.queryForObject("SELECT macs[1]::text FROM atividade_ip", String.class))
                .isEqualTo("00:11:22:33:44:55");
    }

    @Test
    void bancoRecusaMacInvalidoNaLista() {
        // Defesa em profundidade: mesmo que algo escape do interpretador, o tipo MACADDR[] recusa.
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                repository.registrar(List.of(visto("10.0.1.5", null, "isso-nao-e-mac")), H10, H11))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }
}