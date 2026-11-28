package cl.utem.cloudbanking.transferencias.api;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** Estado legible de los Circuit Breakers, y reinicio para repetir la demo (protegido por el gateway). */
@RestController
public class CircuitBreakerController {
    private final CircuitBreakerRegistry registry;

    public CircuitBreakerController(CircuitBreakerRegistry registry) {
        this.registry = registry;
    }

    @GetMapping("/admin/circuit-breakers")
    public List<Map<String, Object>> estado() {
        List<Map<String, Object>> lista = new ArrayList<>();
        registry.getAllCircuitBreakers().forEach(cb -> lista.add(resumen(cb)));
        return lista;
    }

    @PostMapping("/admin/circuit-breakers/{nombre}/reset")
    public Map<String, Object> reset(@PathVariable String nombre) {
        for (CircuitBreaker cb : registry.getAllCircuitBreakers()) {
            if (cb.getName().equals(nombre)) {
                cb.reset();
                return resumen(cb);
            }
        }
        throw new ApiException(HttpStatus.NOT_FOUND, "CIRCUIT_BREAKER_NO_EXISTE", "No existe el circuit breaker " + nombre);
    }

    private Map<String, Object> resumen(CircuitBreaker cb) {
        CircuitBreaker.Metrics m = cb.getMetrics();
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("nombre", cb.getName());
        r.put("estado", cb.getState().name());
        r.put("tasaFallas", m.getFailureRate());
        r.put("llamadasFallidas", m.getNumberOfFailedCalls());
        r.put("llamadasExitosas", m.getNumberOfSuccessfulCalls());
        r.put("llamadasRechazadas", m.getNumberOfNotPermittedCalls());
        return r;
    }
}
