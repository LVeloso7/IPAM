package com.projeto.ipam.atividade;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class RegistroColetaRepository {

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

    /* Sinal de vida e progresso parcial, a cada consulta. */
    public void sinalizar(long id, int consultas, int recebidos, int registrados) {
        jdbc.update("""
                UPDATE coleta_atividade
                   SET ultimo_sinal = now(), consultas = ?, ips_recebidos = ?, ips_registrados = ?
                 WHERE id = ?
                """, consultas, recebidos, registrados, id);
    }

    public void encerrar(long id, String situacao, int consultas, int recebidos, int registrados, String erro) {
        jdbc.update("""
                UPDATE coleta_atividade
                   SET situacao = ?, concluida_em = now(), ultimo_sinal = now(), consultas = ?,
                       ips_recebidos = ?, ips_registrados = ?, erro = ?
                 WHERE id = ?
                """, situacao, consultas, recebidos, registrados, erro, id);
    }
}