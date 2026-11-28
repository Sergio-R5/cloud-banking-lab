package cl.utem.cloudbanking.transferencias.saga;

import cl.utem.cloudbanking.transferencias.outbox.OutboxRepositorio;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persiste cada paso de la Saga en una TRANSACCION LOCAL:
 *   UPDATE estado  +  INSERT historial  +  INSERT outbox (si el estado es final)
 * Como el evento se guarda en la misma transaccion que el cambio de estado, nunca puede
 * quedar un estado final sin su evento ni un evento sin su estado (Transactional Outbox).
 */
@Service
public class TransicionServicio {
    private static final Logger log = LoggerFactory.getLogger(TransicionServicio.class);

    private final TransferenciaRepositorio repo;
    private final OutboxRepositorio outbox;
    private final ObjectMapper mapper;

    public TransicionServicio(TransferenciaRepositorio repo, OutboxRepositorio outbox, ObjectMapper mapper) {
        this.repo = repo;
        this.outbox = outbox;
        this.mapper = mapper;
    }

    @Transactional
    public void crearPendiente(Transferencia t) {
        repo.insertar(t);
        repo.insertarHistorial(t.id, null, Estados.PENDIENTE, "Transferencia recibida");
        log.info("SAGA tx={} creada en estado PENDIENTE ({} -> {}, monto {})", t.id, t.cuentaOrigen, t.cuentaDestino, t.monto);
    }

    @Transactional
    public void cambiar(Transferencia t, String nuevo, String codigo, String motivo) {
        if (!Estados.transicionValida(t.estado, nuevo)) {
            throw new IllegalStateException("Transicion no permitida " + t.estado + " -> " + nuevo + " (tx=" + t.id + ")");
        }
        if (!repo.actualizarEstado(t.id, t.estado, nuevo, codigo, motivo)) {
            throw new IllegalStateException("La transferencia " + t.id + " cambio de estado en paralelo; se omite");
        }
        repo.insertarHistorial(t.id, t.estado, nuevo, motivo);
        if (Estados.esFinal(nuevo)) {
            UUID eventId = UUID.randomUUID();
            String tipo = "Transferencia" + nuevo.charAt(0) + nuevo.substring(1).toLowerCase();
            outbox.insertar(eventId, t.id, tipo, evento(eventId, tipo, t, nuevo, codigo, motivo));
        }
        log.info("SAGA tx={} {} -> {}{}", t.id, t.estado, nuevo, motivo == null ? "" : " | " + motivo);
        t.estado = nuevo;
        t.codigoMotivo = codigo;
        t.motivo = motivo;
    }

    @Transactional
    public void registrarRevision(Transferencia t, String motivo) {
        repo.registrarIntentoRecuperacion(t.id, motivo);
        t.intentosRecuperacion++;
        t.motivo = motivo;
        log.warn("SAGA tx={} sigue EN_REVISION (intento {}): {}", t.id, t.intentosRecuperacion, motivo);
    }

    private String evento(UUID eventId, String tipo, Transferencia t, String estado, String codigo, String motivo) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("eventId", eventId);
        e.put("tipo", tipo);
        e.put("transferenciaId", t.id);
        e.put("estado", estado);
        e.put("cuentaOrigen", t.cuentaOrigen);
        e.put("cuentaDestino", t.cuentaDestino);
        e.put("monto", t.monto);
        e.put("codigoMotivo", codigo);
        e.put("motivo", motivo);
        e.put("correlationId", t.correlationId);
        e.put("fecha", Instant.now().toString());
        try {
            return mapper.writeValueAsString(e);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("No se pudo serializar el evento", ex);
        }
    }
}
