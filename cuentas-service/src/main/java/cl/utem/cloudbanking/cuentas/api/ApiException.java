package cl.utem.cloudbanking.cuentas.api;

import org.springframework.http.HttpStatus;

/** Error de negocio con codigo HTTP y codigo legible para el cliente. */
public class ApiException extends RuntimeException {
    private final HttpStatus status;
    private final String codigo;

    public ApiException(HttpStatus status, String codigo, String mensaje) {
        super(mensaje);
        this.status = status;
        this.codigo = codigo;
    }

    public HttpStatus getStatus() { return status; }
    public String getCodigo() { return codigo; }

    public static ApiException noEncontrada(String mensaje) {
        return new ApiException(HttpStatus.NOT_FOUND, "CUENTA_NO_EXISTE", mensaje);
    }
}
