package cl.utem.cloudbanking.transferencias.saga;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public class Transferencia {
    public UUID id;
    public String idempotencyKey;
    @JsonIgnore
    public String hashSolicitud;
    public long cuentaOrigen;
    public long cuentaDestino;
    public BigDecimal monto;
    public String estado;
    public String codigoMotivo;
    public String motivo;
    public String correlationId;
    public int intentosRecuperacion;
    public OffsetDateTime creadaEn;
    public OffsetDateTime actualizadaEn;
}
