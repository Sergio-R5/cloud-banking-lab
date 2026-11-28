package cl.utem.cloudbanking.transferencias.outbox;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class OutboxRepositorio {
    private final NamedParameterJdbcTemplate jdbc;

    public OutboxRepositorio(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insertar(UUID eventId, UUID agregadoId, String tipo, String payload) {
        jdbc.update("INSERT INTO outbox (id, agregado_id, tipo, payload) VALUES (:id, :agregado, :tipo, :payload)",
                new MapSqlParameterSource("id", eventId).addValue("agregado", agregadoId)
                        .addValue("tipo", tipo).addValue("payload", payload));
    }

    /**
     * Eventos aun no publicados. FOR UPDATE SKIP LOCKED evita que dos instancias del
     * publicador envien el mismo evento al mismo tiempo.
     */
    public List<Map<String, Object>> pendientesParaPublicar(int limite) {
        return jdbc.queryForList("SELECT id, tipo, payload FROM outbox WHERE publicado_en IS NULL "
                + "ORDER BY creado_en LIMIT :l FOR UPDATE SKIP LOCKED", new MapSqlParameterSource("l", limite));
    }

    public void marcarPublicado(UUID id) {
        jdbc.update("UPDATE outbox SET publicado_en = now(), intentos = intentos + 1, ultimo_error = NULL WHERE id = :id",
                new MapSqlParameterSource("id", id));
    }

    public void registrarError(UUID id, String error) {
        String recortado = error == null ? null : error.substring(0, Math.min(error.length(), 400));
        jdbc.update("UPDATE outbox SET intentos = intentos + 1, ultimo_error = :e WHERE id = :id",
                new MapSqlParameterSource("id", id).addValue("e", recortado));
    }

    /** Solo demo: vuelve a dejar un evento como pendiente para provocar un mensaje duplicado. */
    public boolean republicar(UUID id) {
        return jdbc.update("UPDATE outbox SET publicado_en = NULL WHERE id = :id", new MapSqlParameterSource("id", id)) == 1;
    }

    public List<Map<String, Object>> listar(UUID agregadoId) {
        if (agregadoId == null) {
            return jdbc.queryForList("SELECT id, agregado_id, tipo, creado_en, publicado_en, intentos, ultimo_error "
                    + "FROM outbox ORDER BY creado_en DESC LIMIT 50", new MapSqlParameterSource());
        }
        return jdbc.queryForList("SELECT id, agregado_id, tipo, creado_en, publicado_en, intentos, ultimo_error "
                + "FROM outbox WHERE agregado_id = :a ORDER BY creado_en", new MapSqlParameterSource("a", agregadoId));
    }
}
