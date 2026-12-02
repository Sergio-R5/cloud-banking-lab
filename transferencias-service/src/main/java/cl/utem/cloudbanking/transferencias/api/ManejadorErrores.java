package cl.utem.cloudbanking.transferencias.api;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import javax.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class ManejadorErrores {
    private static final Logger log = LoggerFactory.getLogger(ManejadorErrores.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<Object> negocio(ApiException e, HttpServletRequest req) {
        log.info("Respuesta {} {}: {}", e.getStatus().value(), e.getCodigo(), e.getMessage());
        return cuerpo(e.getStatus(), e.getCodigo(), e.getMessage(), req);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Object> validacion(MethodArgumentNotValidException e, HttpServletRequest req) {
        String detalle = e.getBindingResult().getFieldErrors().stream()
                .map(f -> f.getField() + ": " + f.getDefaultMessage())
                .collect(Collectors.joining("; "));
        return cuerpo(HttpStatus.BAD_REQUEST, "VALIDACION", detalle, req);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Object> tipoInvalido(MethodArgumentTypeMismatchException e, HttpServletRequest req) {
        String mensaje = "El parametro '" + e.getName() + "' no tiene el formato esperado";
        return cuerpo(HttpStatus.BAD_REQUEST, "FORMATO_INVALIDO", mensaje, req);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<Object> parametroFaltante(MissingServletRequestParameterException e, HttpServletRequest req) {
        String mensaje = "Falta el parametro requerido '" + e.getParameterName() + "'";
        return cuerpo(HttpStatus.BAD_REQUEST, "PARAMETRO_REQUERIDO", mensaje, req);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Object> cuerpoInvalido(HttpMessageNotReadableException e, HttpServletRequest req) {
        return cuerpo(HttpStatus.BAD_REQUEST, "FORMATO_INVALIDO", "El cuerpo JSON no es legible o tiene un formato invalido", req);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Object> metodoNoSoportado(HttpRequestMethodNotSupportedException e, HttpServletRequest req) {
        String mensaje = "Metodo HTTP " + e.getMethod() + " no permitido para esta ruta";
        return cuerpo(HttpStatus.METHOD_NOT_ALLOWED, "METODO_NO_PERMITIDO", mensaje, req);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<Object> mediaTypeNoSoportado(HttpMediaTypeNotSupportedException e, HttpServletRequest req) {
        return cuerpo(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "CONTENT_TYPE_INVALIDO", "Se requiere Content-Type application/json", req);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> inesperado(Exception e, HttpServletRequest req) {
        log.error("Error inesperado", e);
        return cuerpo(HttpStatus.INTERNAL_SERVER_ERROR, "ERROR_INTERNO", "Error inesperado, intente mas tarde", req);
    }

    private ResponseEntity<Object> cuerpo(HttpStatus status, String codigo, String mensaje, HttpServletRequest req) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("error", codigo);
        m.put("mensaje", mensaje);
        m.put("ruta", req.getRequestURI());
        String cid = MDC.get("cid");
        if (cid != null && !cid.isBlank()) {
            m.put("correlationId", cid);
        }
        m.put("fecha", Instant.now().toString());
        return ResponseEntity.status(status).body(m);
    }
}