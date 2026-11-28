package cl.utem.cloudbanking.transferencias.cliente;

/**
 * Respuesta 4xx de cuentas-service: la operacion fue RECHAZADA de forma definitiva
 * (fondos insuficientes, cuenta bloqueada, cuenta inexistente...). No se reintenta
 * y no cuenta como falla para el Circuit Breaker.
 */
public class ErrorNegocioException extends RuntimeException {
    private final int status;
    private final String codigo;

    public ErrorNegocioException(int status, String codigo, String mensaje) {
        super(mensaje);
        this.status = status;
        this.codigo = codigo;
    }

    public int getStatus() { return status; }
    public String getCodigo() { return codigo; }
}
