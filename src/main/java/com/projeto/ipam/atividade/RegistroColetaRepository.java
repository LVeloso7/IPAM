package com.projeto.ipam.atividade;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class RegistroColetaRepository {

    private static final String COLUNAS = """
            id, origem, situacao, faixa::text AS faixa, janela_inicio, janela_fim, iniciada_em,
            concluida_em, consultas, ips_registrados, ips_descobertos, ips_expirados, solicitada_por, erro
            """;

    private final JdbcTemplate jdbc;

    public RegistroColetaRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /*
     * Coleta "em andamento" sem sinal de vida recente: morreu junto com o processo.
     */
    public int encerrarInterrompidas(Duration semSinal) {
        return jdbc.update("""
                UPDATE coleta_atividade
                   SET situacao = 'FALHOU', concluida_em = now(),
                       erro = 'Interrompida: o IPAM parou antes de concluir a coleta'
                 WHERE situacao = 'EM_ANDAMENTO'
                   AND ultimo_sinal < now() - CAST(? AS integer) * interval '1 second'
                """, (int) semSinal.toSeconds());
    }

    /*
     * Vazio quando já existe uma coleta agendada em andamento (índice único
     * parcial).
     */
    public Optional<Long> iniciarAgendada(Instant inicio, Instant fim) {
        try {
            return Optional.ofNullable(jdbc.queryForObject("""
                    INSERT INTO coleta_atividade (origem, janela_inicio, janela_fim, situacao)
                    VALUES ('AGENDADA', ?, ?, 'EM_ANDAMENTO')
                    RETURNING id
                    """, Long.class, inicio.atOffset(ZoneOffset.UTC), fim.atOffset(ZoneOffset.UTC)));
        } catch (DuplicateKeyException outraEmAndamento) {
            return Optional.empty();
        }
    }

    /*
     * Uma janela da coleta retroativa. Vazio se outra janela retroativa estiver em
     * andamento.
     */
    public Optional<Long> iniciarRetroativa(String usuario, Instant inicio, Instant fim) {
        try {
            return Optional.ofNullable(jdbc.queryForObject("""
                    INSERT INTO coleta_atividade (origem, solicitada_por, janela_inicio, janela_fim, situacao)
                    VALUES ('RETROATIVA', ?, ?, ?, 'EM_ANDAMENTO')
                    RETURNING id
                    """, Long.class, usuario, inicio.atOffset(ZoneOffset.UTC), fim.atOffset(ZoneOffset.UTC)));
        } catch (DuplicateKeyException outraEmAndamento) {
            return Optional.empty();
        }
    }

    /*
     * Abre uma coleta sob demanda, verificando o intervalo mínimo na mesma
     * instrução
     * (sem janela entre conferir e gravar). Vazio: a faixa foi atualizada há pouco.
     * DuplicateKeyException: outra coleta sob demanda está em andamento (índice
     * único).
     */
    public Optional<Long> iniciarSobDemanda(String usuario, FaixaIpv4 faixa, Instant inicio, Instant fim,
            Duration intervaloMinimo) {
        return jdbc.queryForList("""
                INSERT INTO coleta_atividade (origem, solicitada_por, faixa, janela_inicio, janela_fim, situacao)
                SELECT 'SOB_DEMANDA', ?, CAST(? AS cidr), ?, ?, 'EM_ANDAMENTO'
                 WHERE NOT EXISTS (
                       SELECT 1 FROM coleta_atividade
                        WHERE origem = 'SOB_DEMANDA' AND faixa = CAST(? AS cidr)
                          AND iniciada_em > now() - CAST(? AS integer) * interval '1 second')
                RETURNING id
                """, Long.class, usuario, faixa.toString(), inicio.atOffset(ZoneOffset.UTC),
                fim.atOffset(ZoneOffset.UTC), faixa.toString(), (int) intervaloMinimo.toSeconds())
                .stream().findFirst();
    }

    /* Sinal de vida e progresso parcial, a cada consulta. */
    public void sinalizar(long id, int consultas, int recebidos, int registrados) {
        jdbc.update("""
                UPDATE coleta_atividade
                   SET ultimo_sinal = now(), consultas = ?, ips_recebidos = ?, ips_registrados = ?
                 WHERE id = ?
                """, consultas, recebidos, registrados, id);
    }

    public void encerrar(long id, String situacao, int consultas, int recebidos, int registrados,
            int descobertos, int expirados, String erro) {
        jdbc.update("""
                UPDATE coleta_atividade
                   SET situacao = ?, concluida_em = now(), ultimo_sinal = now(), consultas = ?,
                       ips_recebidos = ?, ips_registrados = ?, ips_descobertos = ?, ips_expirados = ?, erro = ?
                 WHERE id = ?
                """, situacao, consultas, recebidos, registrados, descobertos, expirados, erro, id);
    }

    public Optional<ColetaResponse> buscar(long id) {
        return jdbc.query("SELECT " + COLUNAS + " FROM coleta_atividade WHERE id = ?",
                RegistroColetaRepository::mapear, id).stream().findFirst();
    }

    public List<ColetaResponse> recentes(int limite) {
        return jdbc.query("SELECT " + COLUNAS + " FROM coleta_atividade ORDER BY id DESC LIMIT ?",
                RegistroColetaRepository::mapear, limite);
    }

    /*
     * Última coleta concluída que cobriu a sub-rede: a agendada ou uma sob demanda
     * dela.
     */
    public Optional<ColetaResponse> ultimaConcluida(String cidr) {
        return jdbc.query("SELECT " + COLUNAS + """
                 FROM coleta_atividade
                WHERE situacao = 'CONCLUIDA' AND (origem = 'AGENDADA' OR faixa = CAST(? AS cidr))
                ORDER BY concluida_em DESC LIMIT 1
                """, RegistroColetaRepository::mapear, cidr).stream().findFirst();
    }

    public Optional<Long> emAndamento(String cidr) {
        return jdbc.queryForList("""
                SELECT id FROM coleta_atividade
                 WHERE origem = 'SOB_DEMANDA' AND situacao = 'EM_ANDAMENTO' AND faixa = CAST(? AS cidr)
                """, Long.class, cidr).stream().findFirst();
    }

    public Optional<Instant> ultimoPedido(String cidr) {
        OffsetDateTime ultimo = jdbc.queryForObject("""
                SELECT max(iniciada_em) FROM coleta_atividade
                 WHERE origem = 'SOB_DEMANDA' AND faixa = CAST(? AS cidr)
                """, OffsetDateTime.class, cidr);
        return Optional.ofNullable(ultimo).map(OffsetDateTime::toInstant);
    }

    private static ColetaResponse mapear(ResultSet rs, int linha) throws SQLException {
        return new ColetaResponse(
                rs.getLong("id"), rs.getString("origem"), rs.getString("situacao"), rs.getString("faixa"),
                rs.getObject("janela_inicio", OffsetDateTime.class), rs.getObject("janela_fim", OffsetDateTime.class),
                rs.getObject("iniciada_em", OffsetDateTime.class), rs.getObject("concluida_em", OffsetDateTime.class),
                rs.getInt("consultas"), rs.getInt("ips_registrados"),
                rs.getInt("ips_descobertos"), rs.getInt("ips_expirados"),
                rs.getString("solicitada_por"), rs.getString("erro"));
    }
}
