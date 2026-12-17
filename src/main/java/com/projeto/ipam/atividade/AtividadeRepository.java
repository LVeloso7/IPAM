package com.projeto.ipam.atividade;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AtividadeRepository {

    /*
     * Só expira descobertos quando a coleta está saudável: coletas agendadas
     * concluídas em pelo menos 90% das horas dos últimos 7 dias (151 de 168).
     * Sem isso, uma parada do FortiAnalyzer faria os IPs "sumirem" do tráfego e
     * o IPAM apagaria cadastros que continuam em uso.
     */
    static final int COLETAS_MINIMAS_7_DIAS = 151;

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

    /*
     * Cadastra como DESCOBERTO cada IP visto nos últimos 30 dias que ainda não está
     * cadastrado, na sub-rede mais específica que o contém. Endereço de rede e de
     * broadcast ficam de fora (as mesmas regras do cadastro manual).
     * ON CONFLICT: se alguém cadastrar o mesmo IP ao mesmo tempo, vale o cadastro
     * manual.
     * Hoje há uma VRF só; com várias, a mesma faixa em duas VRFs precisaria de
     * regra própria.
     */
    private static final String DESCOBRIR = """
            INSERT INTO endereco_ip (sub_rede_id, vrf_id, endereco, mac, status, gateway, origem, criado_por)
            SELECT s.id, s.vrf_id, a.endereco, a.macs[1], 'EM_USO', false, 'DESCOBERTO', 'coleta'
              FROM atividade_ip a
              CROSS JOIN LATERAL (
                    SELECT r.id, r.vrf_id, r.cidr FROM sub_rede r
                     WHERE r.cidr >>= a.endereco
                     ORDER BY masklen(r.cidr) DESC
                     LIMIT 1) s
             WHERE a.ultimo_visto >= now() - interval '30 days'
               AND NOT (family(s.cidr) = 4 AND masklen(s.cidr) <= 30
                        AND host(a.endereco) IN (host(network(s.cidr)), host(broadcast(s.cidr))))
               AND NOT EXISTS (SELECT 1 FROM endereco_ip i
                                WHERE i.vrf_id = s.vrf_id AND i.endereco = a.endereco)
            ON CONFLICT ON CONSTRAINT uq_ip_vrf DO NOTHING
            """;

    /*
     * Remove os descobertos que ninguém revisou e que não aparecem no tráfego há
     * 30 dias (DHCP, equipamento desligado). Um IP editado por alguém já virou
     * MANUAL e nunca entra aqui.
     */
    private static final String EXPIRAR = """
            DELETE FROM endereco_ip i
             WHERE i.origem = 'DESCOBERTO'
               AND NOT i.gateway
               AND NOT EXISTS (SELECT 1 FROM atividade_ip a
                                WHERE a.endereco = i.endereco
                                  AND a.ultimo_visto >= now() - interval '30 days')
               AND (SELECT count(*) FROM coleta_atividade c
                     WHERE c.origem = 'AGENDADA' AND c.situacao = 'CONCLUIDA'
                       AND c.janela_inicio >= now() - interval '7 days') >= ?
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

    /** @return quantos IPs foram cadastrados como descobertos */
    public int descobrirNovos() {
        return jdbc.update(DESCOBRIR);
    }

    /**
     * @return quantos descobertos foram removidos (zero se a coleta não está
     *         saudável)
     */
    public int expirarDescobertos() {
        return jdbc.update(EXPIRAR, COLETAS_MINIMAS_7_DIAS);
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

    /* Tudo o que a coleta sabe sobre um IP, para a ficha. */
    public Optional<AtividadeDetalheResponse> buscar(String endereco) {
        return jdbc.query("""
                SELECT host(endereco) AS endereco, primeiro_visto, ultimo_visto, sessoes, hostname,
                       CAST(macs AS text[]) AS macs, tipos_dispositivo, fortigates, interface_origem
                  FROM atividade_ip
                 WHERE endereco = CAST(? AS inet)
                """, (rs, n) -> new AtividadeDetalheResponse(
                rs.getString("endereco"),
                rs.getObject("primeiro_visto", OffsetDateTime.class),
                rs.getObject("ultimo_visto", OffsetDateTime.class),
                rs.getLong("sessoes"),
                rs.getString("hostname"),
                lista(rs, "macs"),
                lista(rs, "tipos_dispositivo"),
                lista(rs, "fortigates"),
                rs.getString("interface_origem")),
                endereco).stream().findFirst();
    }

    private static List<String> lista(ResultSet rs, String coluna) throws SQLException {
        java.sql.Array array = rs.getArray(coluna);
        return array == null ? List.of() : List.of((String[]) array.getArray());
    }
}
