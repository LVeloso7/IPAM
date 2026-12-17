package com.projeto.ipam.historico;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditoriaAlteracaoService {

    private static final Logger log = LoggerFactory.getLogger(AuditoriaAlteracaoService.class);

    private final JdbcTemplate jdbc;

    public AuditoriaAlteracaoService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /*
     * MANDATORY: só pode ser chamado dentro da transação da própria alteração.
     * Se a alteração falhar, o registro desaparece junto; se o registro falhar,
     * a alteração também não acontece. Nunca uma sem a outra.
     * Valores iguais não geram registro.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void registrar(String autor, TipoAlteracao tipo, long itemId, String identificacao,
            String campo, String anterior, String novo) {
        if (Objects.equals(anterior, novo)) {
            return;
        }
        String autorNormalizado = autor == null ? "" : autor.strip().toLowerCase(Locale.ROOT);
        jdbc.update("""
                INSERT INTO auditoria_alteracao
                       (autor, tipo, item_id, identificacao, campo, valor_anterior, valor_novo)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, autorNormalizado, tipo.name(), itemId, identificacao, campo, anterior, novo);
        // Os valores ficam fora do log: são texto livre (descrições) e já estão no banco.
        log.info("AUDITORIA_ALTERACAO tipo={} item={} campo={} autor={}", tipo, itemId, campo, autorNormalizado);
    }

    @Transactional(readOnly = true)
    public List<RegistroAlteracaoResponse> listar() {
        return jdbc.query("""
                SELECT id, ocorrido_em, autor, tipo, item_id, identificacao, campo, valor_anterior, valor_novo
                  FROM auditoria_alteracao
                 ORDER BY ocorrido_em DESC, id DESC
                 LIMIT 200
                """, (rs, n) -> new RegistroAlteracaoResponse(
                        rs.getLong("id"),
                        rs.getObject("ocorrido_em", OffsetDateTime.class),
                        rs.getString("autor"),
                        rs.getString("tipo"),
                        rs.getLong("item_id"),
                        rs.getString("identificacao"),
                        rs.getString("campo"),
                        rs.getString("valor_anterior"),
                        rs.getString("valor_novo")));
    }
}