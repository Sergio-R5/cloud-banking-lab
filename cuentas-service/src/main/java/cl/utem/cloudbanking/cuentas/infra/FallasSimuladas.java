package cl.utem.cloudbanking.cuentas.infra;

import cl.utem.cloudbanking.cuentas.api.ApiException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * "Interruptor de fallas" para la demostracion. Afecta SOLO a los creditos:
 *  - ERROR: responde 503 (servicio caido) -> reintentos y apertura del Circuit Breaker.
 *  - LENTO: espera demoraMs ANTES de procesar -> timeout ambiguo en el orquestador.
 * Se desactiva con FALLAS_HABILITADAS=false.
 */
@Component
public class FallasSimuladas {
    private static final Logger log = LoggerFactory.getLogger(FallasSimuladas.class);

    private final boolean habilitadas;
    private volatile String modo = "NINGUNA";
    private volatile int demoraMs = 4000;

    public FallasSimuladas(@Value("${app.fallas.habilitadas:true}") boolean habilitadas) {
        this.habilitadas = habilitadas;
    }

    public void configurar(String nuevoModo, Integer nuevaDemoraMs) {
        if (!habilitadas) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FALLAS_DESHABILITADAS", "La simulacion de fallas esta deshabilitada");
        }
        modo = nuevoModo;
        if (nuevaDemoraMs != null && nuevaDemoraMs > 0) {
            demoraMs = Math.min(nuevaDemoraMs, 30000);
        }
        log.warn("Simulacion de fallas en creditos: modo={} demoraMs={}", modo, demoraMs);
    }

    public Map<String, Object> estado() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("habilitadas", habilitadas);
        m.put("modo", modo);
        m.put("demoraMs", demoraMs);
        return m;
    }

    /** Se invoca al inicio de cada credito, fuera de la transaccion de base de datos. */
    public void antesDeAcreditar() {
        if ("ERROR".equals(modo)) {
            log.warn("FALLA SIMULADA: credito rechazado con 503");
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "FALLA_SIMULADA", "Servicio de creditos no disponible (falla simulada)");
        }
        if ("LENTO".equals(modo)) {
            log.warn("FALLA SIMULADA: credito demorado {} ms", demoraMs);
            try {
                Thread.sleep(demoraMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
