package cl.utem.cloudbanking.transferencias.saga;

import cl.utem.cloudbanking.transferencias.api.ApiException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Punto de entrada de una transferencia. Aplica IDEMPOTENCIA con el header Idempotency-Key:
 *  - Misma key + mismos datos  -> se devuelve la transferencia original (no se repite el movimiento)
 *  - Misma key + otros datos   -> 409 CONFLICTO_IDEMPOTENCIA
 *  - Key nueva                 -> se crea en PENDIENTE y se ejecuta la Saga
 */
@Service
public class TransferenciaServicio {
    private static final Logger log = LoggerFactory.getLogger(TransferenciaServicio.class);

    private final TransferenciaRepositorio repo;
    private final TransicionServicio transicion;
    private final SagaOrquestador saga;

    public TransferenciaServicio(TransferenciaRepositorio repo, TransicionServicio transicion, SagaOrquestador saga) {
        this.repo = repo;
        this.transicion = transicion;
        this.saga = saga;
    }

    public static class Resultado {
        public final Transferencia transferencia;
        public final boolean repetida;

        Resultado(Transferencia transferencia, boolean repetida) {
            this.transferencia = transferencia;
            this.repetida = repetida;
        }
    }

    public Resultado crear(String idempotencyKey, long origen, long destino, BigDecimal monto, String correlationId) {
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "IDEMPOTENCY_KEY_REQUERIDA",
                    "Debe enviar el header Idempotency-Key (maximo 100 caracteres), por ejemplo un UUID");
        }
        if (origen == destino) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "MISMA_CUENTA", "La cuenta origen y destino deben ser distintas");
        }
        String hash = hash(origen, destino, monto);

        Optional<Transferencia> existente = repo.buscarPorKey(idempotencyKey);
        if (existente.isPresent()) {
            return repetida(existente.get(), hash);
        }

        Transferencia t = new Transferencia();
        t.id = UUID.randomUUID();
        t.idempotencyKey = idempotencyKey;
        t.hashSolicitud = hash;
        t.cuentaOrigen = origen;
        t.cuentaDestino = destino;
        t.monto = monto;
        t.estado = Estados.PENDIENTE;
        t.correlationId = correlationId;
        try {
            transicion.crearPendiente(t);
        } catch (DuplicateKeyException e) {
            // Dos solicitudes con la misma key llegaron al mismo tiempo: gana la primera
            return repetida(repo.buscarPorKey(idempotencyKey).orElseThrow(() -> e), hash);
        }
        return new Resultado(saga.ejecutar(t), false);
    }

    public Transferencia obtener(UUID id) {
        return repo.buscar(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "TRANSFERENCIA_NO_EXISTE",
                "No existe la transferencia " + id));
    }

    public List<Map<String, Object>> historial(UUID id) {
        obtener(id);
        return repo.historial(id);
    }

    public List<Transferencia> listar(Long cuentaId, int limite) {
        return repo.listar(cuentaId, Math.max(1, Math.min(limite, 100)));
    }

    private Resultado repetida(Transferencia t, String hash) {
        if (!t.hashSolicitud.equals(hash)) {
            throw new ApiException(HttpStatus.CONFLICT, "CONFLICTO_IDEMPOTENCIA",
                    "La Idempotency-Key ya se uso con datos distintos (transferencia " + t.id + ")");
        }
        log.info("Solicitud DUPLICADA con la misma Idempotency-Key -> se devuelve la transferencia {} sin repetirla", t.id);
        return new Resultado(t, true);
    }

    static String hash(long origen, long destino, BigDecimal monto) {
        String base = origen + "|" + destino + "|" + monto.stripTrailingZeros().toPlainString();
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(base.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
