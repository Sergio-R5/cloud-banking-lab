package cl.utem.cloudbanking.transferencias.cliente;

/**
 * Timeout, error de conexion o 5xx de cuentas-service. El resultado es AMBIGUO:
 * la operacion pudo o no haberse aplicado. Se reintenta (es idempotente) y cuenta
 * como falla para el Circuit Breaker.
 */
public class ErrorTecnicoException extends RuntimeException {
    public ErrorTecnicoException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
