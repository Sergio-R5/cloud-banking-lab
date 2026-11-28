package cl.utem.cloudbanking.transferencias.saga;

import java.sql.ResultSet;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class TransferenciaRepositorio {
    private final NamedParameterJdbcTemplate jdbc;

    public TransferenciaRepositorio(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final RowMapper<Transferencia> MAPPER = (ResultSet rs, int n) -> {
        Transferencia t = new Transferencia();
        t.id = rs.getObject("id", UUID.class);
        t.idempotencyKey = rs.getString("idempotency_key");
        t.hashSolicitud = rs.getString("hash_solicitud");
        t.cuentaOrigen = rs.getLong("cuenta_origen");
        t.cuentaDestino = rs.getLong("cuenta_destino");
        t.monto = rs.getBigDecimal("monto");
        t.estado = rs.getString("estado");
        t.codigoMotivo = rs.getString("codigo_motivo");
        t.motivo = rs.getString("motivo");
        t.correlationId = rs.getString("correlation_id");
        t.intentosRecuperacion = rs.getInt("intentos_recuperacion");
        t.creadaEn = rs.getObject("creada_en", OffsetDateTime.class);
        t.actualizadaEn = rs.getObject("actualizada_en", OffsetDateTime.class);
        return t;
    };

    public void insertar(Transferencia t) {
        jdbc.update("INSERT INTO transferencias (id, idempotency_key, hash_solicitud, cuenta_origen, cuenta_destino, "
                        + "monto, estado, correlation_id) VALUES (:id, :key, :hash, :origen, :destino, :monto, :estado, :cid)",
                new MapSqlParameterSource("id", t.id).addValue("key", t.idempotencyKey).addValue("hash", t.hashSolicitud)
                        .addValue("origen", t.cuentaOrigen).addValue("destino", t.cuentaDestino).addValue("monto", t.monto)
                        .addValue("estado", t.estado).addValue("cid", t.correlationId));
    }

    public Optional<Transferencia> buscar(UUID id) {
        return jdbc.query("SELECT * FROM transferencias WHERE id = :id", new MapSqlParameterSource("id", id), MAPPER)
                .stream().findFirst();
    }

    public Optional<Transferencia> buscarPorKey(String key) {
        return jdbc.query("SELECT * FROM transferencias WHERE idempotency_key = :k", new MapSqlParameterSource("k", key), MAPPER)
                .stream().findFirst();
    }

    /** Cambio de estado con control optimista: solo se aplica si el estado actual es el esperado. */
    public boolean actualizarEstado(UUID id, String esperado, String nuevo, String codigo, String motivo) {
        return jdbc.update("UPDATE transferencias SET estado = :nuevo, codigo_motivo = :codigo, motivo = :motivo, "
                        + "actualizada_en = now() WHERE id = :id AND estado = :esperado",
                new MapSqlParameterSource("id", id).addValue("esperado", esperado).addValue("nuevo", nuevo)
                        .addValue("codigo", codigo).addValue("motivo", motivo)) == 1;
    }

    public void registrarIntentoRecuperacion(UUID id, String motivo) {
        jdbc.update("UPDATE transferencias SET intentos_recuperacion = intentos_recuperacion + 1, motivo = :motivo, "
                + "actualizada_en = now() WHERE id = :id", new MapSqlParameterSource("id", id).addValue("motivo", motivo));
    }

    public void insertarHistorial(UUID id, String anterior, String nuevo, String detalle) {
        jdbc.update("INSERT INTO transferencia_historial (transferencia_id, estado_anterior, estado_nuevo, detalle) "
                        + "VALUES (:id, :anterior, :nuevo, :detalle)",
                new MapSqlParameterSource("id", id).addValue("anterior", anterior).addValue("nuevo", nuevo)
                        .addValue("detalle", detalle));
    }

    public List<Map<String, Object>> historial(UUID id) {
        return jdbc.queryForList("SELECT estado_anterior, estado_nuevo, detalle, fecha FROM transferencia_historial "
                + "WHERE transferencia_id = :id ORDER BY id", new MapSqlParameterSource("id", id));
    }

    public List<Transferencia> listar(Long cuentaId, int limite) {
        if (cuentaId == null) {
            return jdbc.query("SELECT * FROM transferencias ORDER BY creada_en DESC LIMIT :l",
                    new MapSqlParameterSource("l", limite), MAPPER);
        }
        return jdbc.query("SELECT * FROM transferencias WHERE cuenta_origen = :c OR cuenta_destino = :c "
                + "ORDER BY creada_en DESC LIMIT :l", new MapSqlParameterSource("c", cuentaId).addValue("l", limite), MAPPER);
    }

    /** Transferencias que quedaron a medio camino (caida, timeout ambiguo, circuito abierto). */
    public List<Transferencia> porRecuperar(int antiguedadSegundos, int limite) {
        return jdbc.query("SELECT * FROM transferencias WHERE estado IN ('PENDIENTE', 'DEBITADA', 'EN_REVISION') "
                        + "AND actualizada_en < now() - make_interval(secs => :s) ORDER BY actualizada_en LIMIT :l",
                new MapSqlParameterSource("s", antiguedadSegundos).addValue("l", limite), MAPPER);
    }
}
