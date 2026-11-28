package cl.utem.cloudbanking.cuentas.dominio;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public class Movimiento {
    public long id;
    public long cuentaId;
    public UUID transferenciaId;
    public String tipo;
    public BigDecimal monto;
    public BigDecimal saldoResultante;
    public OffsetDateTime creadoEn;
    /** true cuando la operacion ya existia y se devolvio el resultado anterior (reintento). */
    public Boolean idempotente;
}
