package com.projeto.ipam.pendencia;

import java.util.ArrayList;
import java.util.List;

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
                subRedes ? List.of() : enderecoIpService.listarPorIds(ids));
    }

    private long contar(TipoPendencia tipo, Long dominioId) {
        List<Object> parametros = new ArrayList<>();
        String sql = "SELECT COUNT(*) " + base(tipo) + filtroDominio(dominioId, parametros);
        return jdbc.queryForObject(sql, Long.class, parametros.toArray());
    }

    // A parte comum da contagem e da listagem.
    private static String base(TipoPendencia tipo) {
        return tipo.alvo() == TipoPendencia.Alvo.SUB_REDE
                ? "FROM sub_rede s WHERE (" + tipo.condicao() + ")"
                : "FROM endereco_ip i JOIN sub_rede s ON s.id = i.sub_rede_id WHERE (" + tipo.condicao() + ")";
    }

    private static String filtroDominio(Long dominioId, List<Object> parametros) {
        if (dominioId == null) {
            return "";
        }
        parametros.add(dominioId);
        return " AND s.dominio_id = ?";
    }
}