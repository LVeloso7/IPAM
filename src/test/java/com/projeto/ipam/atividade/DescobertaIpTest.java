package com.projeto.ipam.atividade;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.projeto.ipam.TesteIntegracao;
import com.projeto.ipam.ip.EnderecoIpService;
import com.projeto.ipam.ip.StatusIp;

class DescobertaIpTest extends TesteIntegracao {

    @Autowired
    private AtividadeRepository atividades;

    @Autowired
    private EnderecoIpService enderecoIpService;

    private void visto(String endereco, int diasAtras, String macs) {
        jdbc.update("""
                INSERT INTO atividade_ip (endereco, primeiro_visto, ultimo_visto, macs)
                VALUES (CAST(? AS inet), now() - make_interval(days => ? + 1), now() - make_interval(days => ?),
                        CAST(? AS macaddr[]))
                """, endereco, diasAtras, diasAtras, macs);
    }

    private void envelhecer(String endereco, int diasAtras) {
        jdbc.update("""
                UPDATE atividade_ip
                   SET primeiro_visto = now() - make_interval(days => ? + 1),
                       ultimo_visto = now() - make_interval(days => ?)
                 WHERE endereco = CAST(? AS inet)
                """, diasAtras, diasAtras, endereco);
    }

    // 151 coletas agendadas concluídas nas últimas horas: coleta saudável.
    private void coletaSaudavel() {
        jdbc.update("""
                INSERT INTO coleta_atividade (origem, janela_inicio, janela_fim, situacao, concluida_em)
                SELECT 'AGENDADA', now() - make_interval(hours => h + 1), now() - make_interval(hours => h),
                       'CONCLUIDA', now()
                  FROM generate_series(0, 150) AS h
                """);
    }

    private String coluna(String coluna, String endereco) {
        return jdbc.queryForObject("SELECT " + coluna + " FROM endereco_ip WHERE endereco = CAST(? AS inet)",
                String.class, endereco);
    }

    private long cadastrados(String endereco) {
        return jdbc.queryForObject("SELECT count(*) FROM endereco_ip WHERE endereco = CAST(? AS inet)",
                Long.class, endereco);
    }

    @BeforeEach
    void rede() {
        var vrf = vrf("Global");
        var dominio = dominio("A");
        subRede(vrf, dominio, "10.0.1.0/24");
        subRede(vrf, dominio, "10.0.1.128/25");
    }

    @Test
    void cadastraOsVistosNaSubRedeMaisEspecifica() {
        visto("10.0.1.5", 1, "{00:11:22:33:44:55}");
        visto("10.0.1.200", 2, "{}");
        visto("10.0.1.0", 1, "{}");     // endereço de rede do /24: nunca é cadastrado
        visto("10.0.1.51", 45, "{}");   // visto há 45 dias: fora da janela de 30

        assertThat(atividades.descobrirNovos()).isEqualTo(2);

        assertThat(coluna("origem", "10.0.1.5")).isEqualTo("DESCOBERTO");
        assertThat(coluna("criado_por", "10.0.1.5")).isEqualTo("coleta");
        assertThat(coluna("mac::text", "10.0.1.5")).isEqualTo("00:11:22:33:44:55");
        assertThat(coluna("(SELECT cidr::text FROM sub_rede WHERE id = sub_rede_id)", "10.0.1.200"))
                .isEqualTo("10.0.1.128/25");
        assertThat(cadastrados("10.0.1.0")).isZero();
        assertThat(cadastrados("10.0.1.51")).isZero();
    }

    @Test
    void naoMexeEmCadastrosExistentesNemCadastraDuasVezes() {
        jdbc.update("""
                INSERT INTO endereco_ip (sub_rede_id, vrf_id, endereco, status, criado_por, responsavel)
                SELECT id, vrf_id, CAST('10.0.1.9' AS inet), 'EM_USO', 'ana', 'Equipe de redes'
                  FROM sub_rede WHERE cidr = '10.0.1.0/24'
                """);
        visto("10.0.1.9", 1, "{}");
        visto("10.0.1.5", 1, "{}");

        assertThat(atividades.descobrirNovos()).isEqualTo(1);
        assertThat(atividades.descobrirNovos()).isZero();
        assertThat(coluna("origem", "10.0.1.9")).isEqualTo("MANUAL");
        assertThat(coluna("responsavel", "10.0.1.9")).isEqualTo("Equipe de redes");
    }

    @Test
    void expiraDescobertoSemAtividadeSoComAColetaSaudavel() {
        visto("10.0.1.5", 1, "{}");
        atividades.descobrirNovos();
        envelhecer("10.0.1.5", 40);

        // Sem histórico de coletas, a ausência no tráfego pode ser falha da coleta: não apaga.
        assertThat(atividades.expirarDescobertos()).isZero();
        assertThat(cadastrados("10.0.1.5")).isEqualTo(1);

        coletaSaudavel();
        assertThat(atividades.expirarDescobertos()).isEqualTo(1);
        assertThat(cadastrados("10.0.1.5")).isZero();
    }

    @Test
    void descobertoEditadoPorAlguemNaoExpiraMais() {
        visto("10.0.1.5", 1, "{}");
        atividades.descobrirNovos();
        long id = jdbc.queryForObject("SELECT id FROM endereco_ip WHERE endereco = '10.0.1.5'", Long.class);

        enderecoIpService.atualizar(id, "pc-financeiro", null, StatusIp.EM_USO, false,
                "Financeiro", null, "ana");
        envelhecer("10.0.1.5", 40);
        coletaSaudavel();

        assertThat(coluna("origem", "10.0.1.5")).isEqualTo("MANUAL");
        assertThat(atividades.expirarDescobertos()).isZero();
        assertThat(cadastrados("10.0.1.5")).isEqualTo(1);
    }
}
