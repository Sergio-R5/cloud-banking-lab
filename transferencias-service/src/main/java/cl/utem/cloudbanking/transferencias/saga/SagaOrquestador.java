package cl.utem.cloudbanking.transferencias.saga;

import static cl.utem.cloudbanking.transferencias.saga.Estados.COMPENSADA;
import static cl.utem.cloudbanking.transferencias.saga.Estados.COMPLETADA;
import static cl.utem.cloudbanking.transferencias.saga.Estados.DEBITADA;
import static cl.utem.cloudbanking.transferencias.saga.Estados.EN_REVISION;
import static cl.utem.cloudbanking.transferencias.saga.Estados.RECHAZADA;

import cl.utem.cloudbanking.transferencias.cliente.CuentasCliente;
import cl.utem.cloudbanking.transferencias.cliente.ErrorNegocioException;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Saga ORQUESTADA de una transferencia. El orquestador (este servicio) decide cada paso:
 *   1. Validar que existan ambas cuentas
 *   2. Debitar la cuenta origen          -> DEBITADA
 *   3. Acreditar la cuenta destino       -> COMPLETADA
 *   3b. Si el credito falla DEFINITIVAMENTE (4xx): compensar = revertir el debito -> COMPENSADA
 *   3c. Si el credito es AMBIGUO (timeout / 5xx tras reintentos): primero VERIFICAR con
 *       GET /movimientos que paso realmente, y solo si el credito no existe se compensa.
 *   Si ni siquiera se puede verificar -> EN_REVISION; el job de recuperacion la retoma despues.
 */
@Component
public class SagaOrquestador {
    private static final Logger log = LoggerFactory.getLogger(SagaOrquestador.class);

    private final CuentasCliente cuentas;
    private final TransicionServicio transicion;

    public SagaOrquestador(CuentasCliente cuentas, TransicionServicio transicion) {
        this.cuentas = cuentas;
        this.transicion = transicion;
    }

    public Transferencia ejecutar(Transferencia t) {
        // Paso 1: validar cuentas (no mueve dinero)
        try {
            cuentas.obtenerCuenta(t.cuentaOrigen);
            cuentas.obtenerCuenta(t.cuentaDestino);
        } catch (ErrorNegocioException e) {
            return finalizar(t, RECHAZADA, e.getCodigo(), e.getMessage());
        } catch (RuntimeException e) {
            return finalizar(t, RECHAZADA, "SERVICIO_CUENTAS_NO_DISPONIBLE",
                    "No se pudo validar las cuentas; no se movio dinero (" + e.getMessage() + ")");
        }

        // Paso 2: debitar origen
        try {
            cuentas.debitar(t.cuentaOrigen, t.id, t.monto);
            transicion.cambiar(t, DEBITADA, null, "Debito aplicado en cuenta " + t.cuentaOrigen);
        } catch (ErrorNegocioException e) {
            return finalizar(t, RECHAZADA, e.getCodigo(), e.getMessage());
        } catch (RuntimeException e) {
            log.warn("SAGA tx={} debito con resultado AMBIGUO ({}); se verifica", t.id, e.getMessage());
            Optional<List<String>> movimientos = verificar(t);
            if (movimientos.isEmpty()) {
                return aRevision(t, "Debito ambiguo y no se pudo verificar: " + e.getMessage());
            }
            if (!movimientos.get().contains("DEBITO")) {
                return finalizar(t, RECHAZADA, "SERVICIO_CUENTAS_NO_DISPONIBLE",
                        "El debito no se aplico (verificado); no se movio dinero");
            }
            transicion.cambiar(t, DEBITADA, "CONFIRMADA_TRAS_VERIFICAR", "Debito confirmado tras verificar");
        }

        // Paso 3: acreditar destino (o compensar)
        return acreditarOCompensar(t);
    }

    /** Usado por el job de recuperacion para terminar sagas que quedaron a medio camino. */
    public Transferencia reanudar(Transferencia t) {
        log.info("RECUPERACION tx={} en estado {}: verificando movimientos reales", t.id, t.estado);
        if (Estados.PENDIENTE.equals(t.estado)) {
            // La saga se interrumpio (p. ej. caida del servicio) antes de terminar el primer paso
            transicion.cambiar(t, EN_REVISION, "REQUIERE_VERIFICACION", "Recuperacion: saga interrumpida en PENDIENTE");
        }
        Optional<List<String>> movimientos = verificar(t);
        if (movimientos.isEmpty()) {
            return aRevision(t, "Recuperacion: cuentas-service sigue sin responder");
        }
        List<String> m = movimientos.get();
        if (m.contains("REVERSO")) {
            return finalizar(t, COMPENSADA, "RECUPERADA", "Recuperada: la compensacion ya estaba aplicada");
        }
        if (m.contains("CREDITO")) {
            return finalizar(t, COMPLETADA, "RECUPERADA", "Recuperada: el credito ya estaba aplicado");
        }
        if (m.contains("DEBITO")) {
            if (EN_REVISION.equals(t.estado)) {
                transicion.cambiar(t, DEBITADA, "RECUPERADA", "Recuperada: debito confirmado, se reintenta el credito");
            }
            return acreditarOCompensar(t);
        }
        if (EN_REVISION.equals(t.estado)) {
            return finalizar(t, RECHAZADA, "RECUPERADA", "Recuperada: no se aplico ningun movimiento");
        }
        return aRevision(t, "Recuperacion: estado inconsistente, requiere revision manual");
    }

    private Transferencia acreditarOCompensar(Transferencia t) {
        try {
            cuentas.acreditar(t.cuentaDestino, t.id, t.monto);
            return finalizar(t, COMPLETADA, null, "Credito aplicado en cuenta " + t.cuentaDestino);
        } catch (ErrorNegocioException e) {
            log.warn("SAGA tx={} credito RECHAZADO definitivamente ({}): se compensa", t.id, e.getCodigo());
            return compensar(t, e.getCodigo(), e.getMessage());
        } catch (RuntimeException e) {
            log.warn("SAGA tx={} credito con resultado AMBIGUO ({}); se VERIFICA antes de compensar", t.id, e.getMessage());
            Optional<List<String>> movimientos = verificar(t);
            if (movimientos.isEmpty()) {
                return aRevision(t, "Credito ambiguo y no se pudo verificar: " + e.getMessage());
            }
            if (movimientos.get().contains("CREDITO")) {
                return finalizar(t, COMPLETADA, "CONFIRMADA_TRAS_VERIFICAR",
                        "El credito si se aplico (verificado despues del timeout); no se compensa");
            }
            return compensar(t, "FALLA_SERVICIO_CUENTAS", "El credito no se aplico tras los reintentos: " + e.getMessage());
        }
    }

    private Transferencia compensar(Transferencia t, String codigo, String causa) {
        try {
            cuentas.revertir(t.cuentaOrigen, t.id, t.monto);
            return finalizar(t, COMPENSADA, codigo, "Debito revertido en cuenta " + t.cuentaOrigen + ". Causa: " + causa);
        } catch (ErrorNegocioException e) {
            if ("TRANSFERENCIA_ACREDITADA".equals(e.getCodigo())) {
                return finalizar(t, COMPLETADA, "CONFIRMADA_TRAS_VERIFICAR", "El credito habia llegado; no se compensa");
            }
            return aRevision(t, "Compensacion rechazada (" + e.getCodigo() + "): " + e.getMessage());
        } catch (RuntimeException e) {
            return aRevision(t, "Compensacion pendiente, cuentas-service no disponible: " + e.getMessage());
        }
    }

    private Optional<List<String>> verificar(Transferencia t) {
        try {
            List<String> tipos = cuentas.tiposDeMovimiento(t.id);
            log.info("SAGA tx={} verificacion: movimientos reales = {}", t.id, tipos);
            return Optional.of(tipos);
        } catch (RuntimeException e) {
            log.warn("SAGA tx={} no se pudo verificar: {}", t.id, e.getMessage());
            return Optional.empty();
        }
    }

    private Transferencia finalizar(Transferencia t, String estado, String codigo, String motivo) {
        transicion.cambiar(t, estado, codigo, motivo);
        return t;
    }

    private Transferencia aRevision(Transferencia t, String motivo) {
        if (EN_REVISION.equals(t.estado)) {
            transicion.registrarRevision(t, motivo);
        } else {
            transicion.cambiar(t, EN_REVISION, "REQUIERE_VERIFICACION", motivo);
        }
        return t;
    }
}
