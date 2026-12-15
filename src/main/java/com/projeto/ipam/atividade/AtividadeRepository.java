package com.projeto.ipam.atividade;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import java.sql.ResultSet;

import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AtividadeRepository {

    /*
     * Regras do registro:
     * - IP fora de qualquer sub-rede cadastrada é descartado (WHERE EXISTS).
     * - primeiro_visto só recua e ultimo_visto só avança: uma janela antiga
     * processada depois (reprocessamento, atraso) nunca "rejuvenesce" um IP.
     * - Os detalhes (FortiGate, hostname, MACs...) só mudam com uma observação
     * tão recente quanto a guardada. Hostname e MACs ausentes não apagam os
     * conhecidos.
     */
    private static final String REGISTRAR = """
            INSERT INTO atividade_ip AS a (endereco, primeiro_visto, ultimo_visto, fortigates,
                                           interface_origem, hostname, macs, tipos_dispositivo, sessoes)
            SELECT CAST(? AS inet), ?, ?, ?, ?, ?, CAST(? AS macaddr[]), ?, ?
            WHERE EXISTS (SELECT 1 FROM sub_rede s WHERE s.cidr >>= CAST(? AS inet))
            ON CONFLICT (endereco) DO UPDATE SET
                primeiro_visto    = LEAST(a.primeiro_visto, EXCLUDED.primeiro_visto),
                ultimo_visto      = GREATEST(a.ultimo_visto, EXCLUDED.ultimo_visto),
                fortigates        = CASE WHEN EXCLUDED.ultimo_visto >= a.ultimo_visto
                                         THEN EXCLUDED.fortigates ELSE a.fortigates END,
                interface_origem  = CASE WHEN EXCLUDED.ultimo_visto >= a.ultimo_visto
                                         THEN EXCLUDED.interface_origem ELSE a.interface_origem END,
                hostname          = CASE WHEN EXCLUDED.ultimo_visto >= a.ultimo_visto
                                         THEN COALESCE(EXCLUDED.hostname, a.hostname) ELSE a.hostname END,
                macs              = CASE WHEN EXCLUDED.ultimo_visto >= a.ultimo_visto
                                          AND cardinality(EXCLUDED.macs) > 0
                                         THEN EXCLUDED.macs ELSE a.macs END,
                tipos_dispositivo = CASE WHEN EXCLUDED.ultimo_visto >= a.ultimo_visto
                                          AND cardinality(EXCLUDED.tipos_dispositivo) > 0
                                         THEN EXCLUDED.tipos_dispositivo ELSE a.tipos_dispositivo END,
                sessoes           = CASE WHEN EXCLUDED.ultimo_visto >= a.ultimo_visto
                                         THEN EXCLUDED.sessoes ELSE a.sessoes END,
                atualizado_em     = now()
            """;

    private final JdbcTemplate jdbc;

    public AtividadeRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Registra o que foi visto numa janela de coleta. A precisão é a da janela:
     * o IP foi visto em algum momento entre o início e o fim dela.
     *
     * @return quantos IPs foram registrados (os de dentro das sub-redes
     *         cadastradas)
     */
    public int registrar(List<AtividadeObservada> observacoes, Instant inicioJanela, Instant fimJanela) {
        if (observacoes.isEmpty()) {
            return 0;
        }
        OffsetDateTime inicio = inicioJanela.atOffset(ZoneOffset.UTC);
        OffsetDateTime fim = fimJanela.atOffset(ZoneOffset.UTC);

        int[] linhas = jdbc.batchUpdate(REGISTRAR, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(PreparedStatement ps, int i) throws SQLException {
                AtividadeObservada o = observacoes.get(i);
                Connection conexao = ps.getConnection();
                ps.setString(1, o.endereco());
                ps.setObject(2, inicio);
                ps.setObject(3, fim);
                ps.setArray(4, conexao.createArrayOf("text", o.fortigates().toArray()));
                ps.setString(5, o.interfaceOrigem());
                ps.setString(6, o.hostname());
                ps.setArray(7, conexao.createArrayOf("text", o.macs().toArray()));
                ps.setArray(8, conexao.createArrayOf("text", o.tiposDispositivo().toArray()));
                ps.setLong(9, o.sessoes());
                ps.setString(10, o.endereco());
            }

            @Override
            public int getBatchSize() {
                return observacoes.size();
            }
        });
        return (int) Arrays.stream(linhas).filter(n -> n > 0).count();
    }

    public Optional<String> cidrDaSubRede(long subRedeId) {
        return jdbc.queryForList("SELECT cidr::text FROM sub_rede WHERE id = ?", String.class, subRedeId)
                .stream().findFirst();
    }

    /*
     * IPs vistos cujo lugar mais específico é esta sub-rede (os de uma filha ficam
     * na filha).
     */
    public List<AtividadeIpResponse> listarDaSubRede(long subRedeId) {
        return jdbc.query("""
                SELECT host(a.endereco) AS endereco, a.primeiro_visto, a.ultimo_visto, a.sessoes,
                       a.hostname, CAST(a.macs AS text[]) AS macs, a.tipos_dispositivo
                  FROM atividade_ip a
                  JOIN sub_rede s ON s.id = ? AND s.cidr >>= a.endereco
                 WHERE NOT EXISTS (SELECT 1 FROM sub_rede f
                                    WHERE f.cidr << s.cidr AND f.cidr >>= a.endereco)
                 ORDER BY a.endereco
                 LIMIT 5000
                """, (rs, n) -> new AtividadeIpResponse(
                rs.getString("endereco"),
                rs.getObject("primeiro_visto", OffsetDateTime.class),
                rs.getObject("ultimo_visto", OffsetDateTime.class),
                rs.getLong("sessoes"),
                rs.getString("hostname"),
                lista(rs, "macs"),
                lista(rs, "tipos_dispositivo")),
                subRedeId);
    }

    private static List<String> lista(ResultSet rs, String coluna) throws SQLException {
        java.sql.Array array = rs.getArray(coluna);
        return array == null ? List.of() : List.of((String[]) array.getArray());
    }

}