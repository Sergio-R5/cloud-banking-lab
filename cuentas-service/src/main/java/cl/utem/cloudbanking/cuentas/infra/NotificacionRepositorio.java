package cl.utem.cloudbanking.cuentas.infra;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class NotificacionRepositorio {
    private final NamedParameterJdbcTemplate jdbc;

    public NotificacionRepositorio(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Inserta la notificacion solo si el evento no se habia procesado antes.
     * @return true si es nueva, false si era un duplicado (entrega "al menos una vez" de SQS).
     */
    public boolean registrarSiNoExiste(UUID eventId, UUID transferenciaId, String tipoEvento, String detalle) {
        int filas = jdbc.update(
                "INSERT INTO notificaciones (event_id, transferencia_id, tipo_evento, detalle) "
                        + "VALUES (:e, :tx, :tipo, :detalle) ON CONFLICT (event_id) DO NOTHING",
                new MapSqlParameterSource("e", eventId).addValue("tx", transferenciaId)
                        .addValue("tipo", tipoEvento).addValue("detalle", detalle));
        return filas == 1;
    }

    public List<Map<String, Object>> listar(UUID transferenciaId) {
        if (transferenciaId == null) {
            return jdbc.queryForList("SELECT * FROM notificaciones ORDER BY id DESC LIMIT 50", new MapSqlParameterSource());
        }
        return jdbc.queryForList("SELECT * FROM notificaciones WHERE transferencia_id = :tx ORDER BY id",
                new MapSqlParameterSource("tx", transferenciaId));
    }
}
