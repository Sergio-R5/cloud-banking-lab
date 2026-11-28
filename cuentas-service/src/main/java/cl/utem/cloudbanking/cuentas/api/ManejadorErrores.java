package cl.utem.cloudbanking.cuentas.api;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import javax.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** Convierte excepciones en respuestas JSON comprensibles: {error, mensaje, ruta, fecha}. */
@RestControllerAdvice
public class ManejadorErrores {
    private static final Logger log = LoggerFactory.getLogger(ManejadorErrores.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<Map<String, Object>> negocio(ApiException e, HttpServletRequest req) {
        log.info("Respuesta {} {}: {}", e.getStatus().value(), e.getCodigo(), e.getMessage());
        return cuerpo(e.getStatus(), e.getCodigo(), e.getMessage(), req);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> validacion(MethodArgumentNotValidException e, HttpServletRequest req) {
        String detalle = e.getBindingResult().getFieldErrors().stream()
                .map(f -> f.getField() + ": " + f.getDefaultMessage())
                .collect(Collectors.joining("; "));
        return cuerpo(HttpStatus.BAD_REQUEST, "VALIDACION", detalle, req);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<Map<String, Object>> formato(Exception e, HttpServletRequest req) {
        return cuerpo(HttpStatus.BAD_REQUEST, "FORMATO_INVALIDO", "El cuerpo o los parametros no tienen el formato esperado", req);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> inesperado(Exception e, HttpServletRequest req) {
        log.error("Error inesperado", e);
        return cuerpo(HttpStatus.INTERNAL_SERVER_ERROR, "ERROR_INTERNO", "Error inesperado, intente mas tarde", req);
    }

    private ResponseEntity<Map<String, Object>> cuerpo(HttpStatus status, String codigo, String mensaje, HttpServletRequest req) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("error", codigo);
        m.put("mensaje", mensaje);
        m.put("ruta", req.getRequestURI());
        m.put("fecha", Instant.now().toString());
        return ResponseEntity.status(status).body(m);
    }
}
