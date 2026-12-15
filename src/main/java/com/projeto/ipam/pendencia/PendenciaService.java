package com.projeto.ipam.pendencia;

import java.util.ArrayList;
import java.util.List;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.projeto.ipam.comum.DadoInvalidoException;
import com.projeto.ipam.ip.EnderecoIpService;
import com.projeto.ipam.subrede.SubRedeService;

@Service
@Transactional(readOnly = true)
public class PendenciaService {

    // Fixo no servidor: ninguém consegue pedir a base inteira numa requisição.
    public static final int TAMANHO_PAGINA = 100;

    private final JdbcTemplate jdbc;
    private final SubRedeService subRedeService;
    private final EnderecoIpService enderecoIpService;

    public PendenciaService(JdbcTemplate jdbc, SubRedeService subRedeService,
            EnderecoIpService enderecoIpService) {
        this.jdbc = jdbc;
        this.subRedeService = subRedeService;
        this.enderecoIpService = enderecoIpService;
    }

    public long contar(TipoPendencia tipo) {
        return contar(tipo, null);
    }

    public PendenciasResponse listar(TipoPendencia tipo, Long dominioId, int pagina) {
        if (pagina < 0) {
            throw new DadoInvalidoException("A página deve ser zero ou maior");
        }
        long total = contar(tipo, dominioId);

        if (tipo.alvo() == TipoPendencia.Alvo.ATIVIDADE) {
            List<Object> parametros = new ArrayList<>();
            String sql = """
                    SELECT host(a.endereco) AS endereco, a.ultimo_visto, a.sessoes,
                           CAST(a.macs AS text[]) AS macs, a.tipos_dispositivo,
                           s.id AS sub_rede_id, s.cidr::text AS sub_rede_cidr
                    """ + base(tipo) + filtroDominio(dominioId, parametros)
                    + " ORDER BY a.endereco LIMIT ? OFFSET ?";
            parametros.add(TAMANHO_PAGINA);
            parametros.add((long) pagina * TAMANHO_PAGINA);

            List<AtivoNaoCadastradoResponse> ativos = jdbc.query(sql, (rs, n) -> new AtivoNaoCadastradoResponse(
                    rs.getString("endereco"),
                    rs.getObject("ultimo_visto", OffsetDateTime.class),
                    rs.getLong("sessoes"),
                    lista(rs, "macs"),
                    lista(rs, "tipos_dispositivo"),
                    rs.getLong("sub_rede_id"),
                    rs.getString("sub_rede_cidr")), parametros.toArray());
            return new PendenciasResponse(tipo, total, pagina, TAMANHO_PAGINA, List.of(), List.of(), ativos);
        }

        boolean subRedes = tipo.alvo() == TipoPendencia.Alvo.SUB_REDE;
        List<Object> parametros = new ArrayList<>();
        String sql = "SELECT " + (subRedes ? "s.id " : "i.id ")
                + base(tipo)
                + filtroDominio(dominioId, parametros)
                + (subRedes ? " ORDER BY s.cidr" : " ORDER BY i.endereco")
                + " LIMIT ? OFFSET ?";
        parametros.add(TAMANHO_PAGINA);
        parametros.add((long) pagina * TAMANHO_PAGINA);

        List<Long> ids = jdbc.queryForList(sql, Long.class, parametros.toArray());

        return new PendenciasResponse(
                tipo, total, pagina, TAMANHO_PAGINA,
                subRedes ? subRedeService.listarPorIds(ids) : List.of(),
                subRedes ? List.of() : enderecoIpService.listarPorIds(ids),
                List.of());
    }

    private long contar(TipoPendencia tipo, Long dominioId) {
        List<Object> parametros = new ArrayList<>();
        String sql = "SELECT COUNT(*) " + base(tipo) + filtroDominio(dominioId, parametros);
        return jdbc.queryForObject(sql, Long.class, parametros.toArray());
    }

    // A parte comum da contagem e da listagem.
    private static String base(TipoPendencia tipo) {
        String condicao = tipo.condicao();
        return switch (tipo.alvo()) {
            case SUB_REDE -> "FROM sub_rede s WHERE (" + condicao + ")";
            case IP -> "FROM endereco_ip i JOIN sub_rede s ON s.id = i.sub_rede_id WHERE (" + condicao + ")";
            // Cada IP visto entra na sub-rede mais específica que o contém (a mesma regra
            // da hierarquia).
            case ATIVIDADE -> """
                    FROM atividade_ip a
                    JOIN sub_rede s ON s.cidr >>= a.endereco
                     AND NOT EXISTS (SELECT 1 FROM sub_rede f
                                      WHERE f.vrf_id = s.vrf_id AND f.cidr << s.cidr AND f.cidr >>= a.endereco)
                    WHERE (""" + condicao + ")";
        };
    }

    private static List<String> lista(ResultSet rs, String coluna) throws SQLException {
        java.sql.Array array = rs.getArray(coluna);
        return array == null ? List.of() : List.of((String[]) array.getArray());
    }

    private static String filtroDominio(Long dominioId, List<Object> parametros) {
        if (dominioId == null) {
            return "";
        }
        parametros.add(dominioId);
        return " AND s.dominio_id = ?";
    }
}