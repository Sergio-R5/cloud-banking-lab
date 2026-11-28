package cl.utem.cloudbanking.transferencias.cliente;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

/**
 * Cliente HTTP hacia cuentas-service, protegido con:
 *  - Timeout de conexion y de lectura (RestTemplate)
 *  - Retry acotado (3 intentos con backoff exponencial) solo para errores tecnicos
 *  - Circuit Breaker "cuentas": si fallan muchas llamadas, se abre y falla rapido
 * Orden de aspectos de Resilience4j: Retry( CircuitBreaker( llamada ) ).
 */
@Component
public class CuentasCliente {
    private static final Logger log = LoggerFactory.getLogger(CuentasCliente.class);
    private static final String CB = "cuentas";

    private final RestTemplate http;
    private final ObjectMapper mapper;
    private final String baseUrl;

    public CuentasCliente(RestTemplateBuilder builder, ObjectMapper mapper,
                          @Value("${app.cuentas.url}") String baseUrl,
                          @Value("${app.cuentas.timeout-conexion-ms}") long timeoutConexion,
                          @Value("${app.cuentas.timeout-lectura-ms}") long timeoutLectura) {
        this.http = builder
                .setConnectTimeout(Duration.ofMillis(timeoutConexion))
                .setReadTimeout(Duration.ofMillis(timeoutLectura))
                .build();
        this.mapper = mapper;
        this.baseUrl = baseUrl;
    }

    @CircuitBreaker(name = CB)
    @Retry(name = CB)
    public JsonNode obtenerCuenta(long cuentaId) {
        return llamar(HttpMethod.GET, "/cuentas/" + cuentaId, null, "consultar cuenta " + cuentaId);
    }

    @CircuitBreaker(name = CB)
    @Retry(name = CB)
    public JsonNode debitar(long cuentaId, UUID transferenciaId, BigDecimal monto) {
        return llamar(HttpMethod.POST, "/cuentas/" + cuentaId + "/debitos", operacion(transferenciaId, monto), "debitar");
    }

    /** El credito tiene su propio Circuit Breaker ("cuentasCreditos"), el que se demuestra abriendose. */
    @CircuitBreaker(name = "cuentasCreditos")
    @Retry(name = CB)
    public JsonNode acreditar(long cuentaId, UUID transferenciaId, BigDecimal monto) {
        return llamar(HttpMethod.POST, "/cuentas/" + cuentaId + "/creditos", operacion(transferenciaId, monto), "acreditar");
    }

    @CircuitBreaker(name = CB)
    @Retry(name = CB)
    public JsonNode revertir(long cuentaId, UUID transferenciaId, BigDecimal monto) {
        return llamar(HttpMethod.POST, "/cuentas/" + cuentaId + "/reversos", operacion(transferenciaId, monto), "revertir (compensar)");
    }

    /** Consulta que movimientos existen realmente para una transferencia (verificacion antes de compensar). */
    @CircuitBreaker(name = CB)
    @Retry(name = CB)
    public List<String> tiposDeMovimiento(UUID transferenciaId) {
        JsonNode lista = llamar(HttpMethod.GET, "/movimientos?transferenciaId=" + transferenciaId, null, "verificar movimientos");
        List<String> tipos = new ArrayList<>();
        lista.forEach(m -> tipos.add(m.path("tipo").asText()));
        return tipos;
    }

    private Map<String, Object> operacion(UUID transferenciaId, BigDecimal monto) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("transferenciaId", transferenciaId);
        body.put("monto", monto);
        return body;
    }

    private JsonNode llamar(HttpMethod metodo, String ruta, Object body, String accion) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        String cid = MDC.get("cid");
        if (cid != null) {
            headers.set("X-Correlation-Id", cid);
        }
        try {
            log.info("-> cuentas-service: {} ({} {})", accion, metodo, ruta);
            String respuesta = http.exchange(baseUrl + ruta, metodo, new HttpEntity<>(body, headers), String.class).getBody();
            return mapper.readTree(respuesta == null ? "null" : respuesta);
        } catch (HttpClientErrorException e) {
            JsonNode err = leer(e.getResponseBodyAsString());
            String codigo = err.path("error").asText("ERROR_" + e.getRawStatusCode());
            String mensaje = err.path("mensaje").asText(e.getStatusText());
            log.info("<- cuentas-service rechazo {}: {} {}", accion, codigo, mensaje);
            throw new ErrorNegocioException(e.getRawStatusCode(), codigo, mensaje);
        } catch (HttpServerErrorException e) {
            log.warn("<- cuentas-service error {} al {}", e.getRawStatusCode(), accion);
            throw new ErrorTecnicoException("cuentas-service respondio " + e.getRawStatusCode() + " al " + accion, e);
        } catch (ResourceAccessException e) {
            log.warn("<- cuentas-service sin respuesta al {} (timeout/conexion): {}", accion, e.getMessage());
            throw new ErrorTecnicoException("Timeout o error de conexion al " + accion, e);
        } catch (ErrorNegocioException | ErrorTecnicoException e) {
            throw e;
        } catch (Exception e) {
            throw new ErrorTecnicoException("Error inesperado al " + accion + ": " + e.getMessage(), e);
        }
    }

    private JsonNode leer(String json) {
        try {
            return mapper.readTree(json == null || json.isBlank() ? "{}" : json);
        } catch (Exception e) {
            return mapper.createObjectNode();
        }
    }
}
