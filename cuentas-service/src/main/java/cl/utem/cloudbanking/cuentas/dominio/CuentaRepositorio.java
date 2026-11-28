package cl.utem.cloudbanking.cuentas.dominio;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Acceso a datos con SQL explicito (facil de revisar y defender). */
@Repository
public class CuentaRepositorio {
    private final NamedParameterJdbcTemplate jdbc;

    public CuentaRepositorio(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final RowMapper<Cuenta> CUENTA = (ResultSet rs, int n) -> {
        Cuenta c = new Cuenta();
        c.id = rs.getLong("id");
        c.titular = rs.getString("titular");
        c.saldo = rs.getBigDecimal("saldo");
        c.estado = rs.getString("estado");
        c.creadaEn = rs.getObject("creada_en", OffsetDateTime.class);
        return c;
    };

    private static final RowMapper<Movimiento> MOVIMIENTO = (ResultSet rs, int n) -> mapMovimiento(rs);

    private static Movimiento mapMovimiento(ResultSet rs) throws SQLException {
        Movimiento m = new Movimiento();
        m.id = rs.getLong("id");
        m.cuentaId = rs.getLong("cuenta_id");
        m.transferenciaId = rs.getObject("transferencia_id", UUID.class);
        m.tipo = rs.getString("tipo");
        m.monto = rs.getBigDecimal("monto");
        m.saldoResultante = rs.getBigDecimal("saldo_resultante");
        m.creadoEn = rs.getObject("creado_en", OffsetDateTime.class);
        return m;
    }

    public Cuenta crear(String titular, BigDecimal saldoInicial) {
        return jdbc.queryForObject(
                "INSERT INTO cuentas (titular, saldo) VALUES (:titular, :saldo) RETURNING *",
                new MapSqlParameterSource("titular", titular).addValue("saldo", saldoInicial), CUENTA);
    }

    public Optional<Cuenta> buscar(long id) {
        return jdbc.query("SELECT * FROM cuentas WHERE id = :id",
                new MapSqlParameterSource("id", id), CUENTA).stream().findFirst();
    }

    /** SELECT ... FOR UPDATE: bloquea la fila hasta el fin de la transaccion local (evita carreras sobre el saldo). */
    public Optional<Cuenta> buscarParaActualizar(long id) {
        return jdbc.query("SELECT * FROM cuentas WHERE id = :id FOR UPDATE",
                new MapSqlParameterSource("id", id), CUENTA).stream().findFirst();
    }

    /**
     * Bloqueo "por transferencia" (advisory lock de PostgreSQL, se libera al terminar la transaccion).
     * Serializa debito, credito y reverso de una MISMA transferencia aunque toquen cuentas distintas,
     * para que un credito tardio y una compensacion no puedan ejecutarse a la vez.
     */
    public void bloquearTransferencia(UUID transferenciaId) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(:tx, 0))",
                new MapSqlParameterSource("tx", transferenciaId.toString()), rs -> null);
    }

    public void actualizarSaldo(long id, BigDecimal nuevoSaldo) {
        jdbc.update("UPDATE cuentas SET saldo = :saldo WHERE id = :id",
                new MapSqlParameterSource("saldo", nuevoSaldo).addValue("id", id));
    }

    public void cambiarEstado(long id, String estado) {
        jdbc.update("UPDATE cuentas SET estado = :estado WHERE id = :id",
                new MapSqlParameterSource("estado", estado).addValue("id", id));
    }

    public Movimiento insertarMovimiento(long cuentaId, UUID transferenciaId, String tipo, BigDecimal monto, BigDecimal saldoResultante) {
        return jdbc.queryForObject(
                "INSERT INTO movimientos (cuenta_id, transferencia_id, tipo, monto, saldo_resultante) "
                        + "VALUES (:cuenta, :tx, :tipo, :monto, :saldo) RETURNING *",
                new MapSqlParameterSource("cuenta", cuentaId).addValue("tx", transferenciaId)
                        .addValue("tipo", tipo).addValue("monto", monto).addValue("saldo", saldoResultante),
                MOVIMIENTO);
    }

    public Optional<Movimiento> buscarMovimiento(UUID transferenciaId, String tipo) {
        return jdbc.query("SELECT * FROM movimientos WHERE transferencia_id = :tx AND tipo = :tipo",
                new MapSqlParameterSource("tx", transferenciaId).addValue("tipo", tipo), MOVIMIENTO)
                .stream().findFirst();
    }

    public List<Movimiento> movimientosDeTransferencia(UUID transferenciaId) {
        return jdbc.query("SELECT * FROM movimientos WHERE transferencia_id = :tx ORDER BY id",
                new MapSqlParameterSource("tx", transferenciaId), MOVIMIENTO);
    }

    public List<Movimiento> movimientosDeCuenta(long cuentaId) {
        return jdbc.query("SELECT * FROM movimientos WHERE cuenta_id = :c ORDER BY id DESC LIMIT 100",
                new MapSqlParameterSource("c", cuentaId), MOVIMIENTO);
    }
}
