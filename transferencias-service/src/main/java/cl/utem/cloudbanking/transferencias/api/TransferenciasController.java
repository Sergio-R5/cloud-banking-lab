package cl.utem.cloudbanking.transferencias.api;

import cl.utem.cloudbanking.transferencias.outbox.OutboxRepositorio;
import cl.utem.cloudbanking.transferencias.saga.Estados;
import cl.utem.cloudbanking.transferencias.saga.Transferencia;
import cl.utem.cloudbanking.transferencias.saga.TransferenciaServicio;
import cl.utem.cloudbanking.transferencias.saga.TransferenciaServicio.Resultado;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.validation.Valid;
import javax.validation.constraints.DecimalMin;
import javax.validation.constraints.Digits;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Positive;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TransferenciasController {
    private final TransferenciaServicio servicio;
    private final OutboxRepositorio outbox;

    public TransferenciasController(TransferenciaServicio servicio, OutboxRepositorio outbox) {
        this.servicio = servicio;
        this.outbox = outbox;
    }

    public static class CrearTransferenciaRequest {
        @NotNull(message = "es obligatoria")
        @Positive(message = "debe ser un identificador positivo")
        public Long cuentaOrigen;

        @NotNull(message = "es obligatoria")
        @Positive(message = "debe ser un identificador positivo")
        public Long cuentaDestino;

        @NotNull(message = "es obligatorio")
        @DecimalMin(value = "0.01", message = "debe ser un monto positivo")
        @Digits(integer = 13, fraction = 2, message = "debe tener maximo 13 enteros y 2 decimales")
        public BigDecimal monto;
    }

    /**
     * Codigos de respuesta:
     *  201 COMPLETADA | 200 COMPENSADA (se proceso pero se revirtio) | 202 EN_REVISION / en curso
     *  422 RECHAZADA (fondos insuficientes, cuenta bloqueada) | 404 cuenta inexistente
     *  503 servicio de cuentas no disponible | 400 validacion | 409 conflicto de idempotencia
     * Un reintento con la misma Idempotency-Key devuelve la misma respuesta y el header Idempotent-Replayed: true.
     */
    @PostMapping("/transferencias")
    public ResponseEntity<Transferencia> crear(@RequestHeader(value = "Idempotency-Key", required = false) String key,
                                               @Valid @RequestBody CrearTransferenciaRequest req) {
        Resultado r = servicio.crear(key, req.cuentaOrigen, req.cuentaDestino, req.monto, MDC.get("cid"));
        return ResponseEntity.status(estadoHttp(r.transferencia))
                .header("Idempotent-Replayed", String.valueOf(r.repetida))
                .header("Location", "/transferencias/" + r.transferencia.id)
                .body(r.transferencia);
    }

    @GetMapping("/transferencias/{id}")
    public Transferencia obtener(@PathVariable UUID id) {
        return servicio.obtener(id);
    }

    @GetMapping("/transferencias/{id}/historial")
    public List<Map<String, Object>> historial(@PathVariable UUID id) {
        return servicio.historial(id);
    }

    @GetMapping("/transferencias")
    public List<Transferencia> listar(@RequestParam(required = false) Long cuentaId,
                                      @RequestParam(defaultValue = "20") int limite) {
        return servicio.listar(cuentaId, limite);
    }

    // ---------- Demo / administracion (el gateway exige X-Admin-Token) ----------

    @GetMapping("/admin/outbox")
    public List<Map<String, Object>> verOutbox(@RequestParam(required = false) UUID transferenciaId) {
        return outbox.listar(transferenciaId);
    }

    /** Provoca un mensaje duplicado en SQS para demostrar que el consumidor es idempotente. */
    @PostMapping("/admin/outbox/{eventId}/republicar")
    public Map<String, Object> republicar(@PathVariable UUID eventId) {
        if (!outbox.republicar(eventId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "EVENTO_NO_EXISTE", "No existe el evento " + eventId);
        }
        return Map.of("eventId", eventId, "mensaje", "Evento marcado para reenvio; se publicara de nuevo en SQS");
    }

    private static HttpStatus estadoHttp(Transferencia t) {
        switch (t.estado) {
            case Estados.COMPLETADA:
                return HttpStatus.CREATED;
            case Estados.COMPENSADA:
                return HttpStatus.OK;
            case Estados.RECHAZADA:
                if ("CUENTA_NO_EXISTE".equals(t.codigoMotivo)) {
                    return HttpStatus.NOT_FOUND;
                }
                if ("SERVICIO_CUENTAS_NO_DISPONIBLE".equals(t.codigoMotivo)) {
                    return HttpStatus.SERVICE_UNAVAILABLE;
                }
                return HttpStatus.UNPROCESSABLE_ENTITY;
            default:
                return HttpStatus.ACCEPTED;
        }
    }
}
