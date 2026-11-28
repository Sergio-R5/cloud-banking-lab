package cl.utem.cloudbanking.cuentas.api;

import java.math.BigDecimal;
import java.util.UUID;
import javax.validation.constraints.DecimalMin;
import javax.validation.constraints.Digits;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Pattern;
import javax.validation.constraints.Size;

/** Objetos de entrada de la API de cuentas. */
public final class Dtos {
    private Dtos() { }

    public static class CrearCuentaRequest {
        @NotBlank @Size(max = 80)
        public String titular;
        @NotNull @DecimalMin(value = "0.00", message = "debe ser mayor o igual a 0") @Digits(integer = 13, fraction = 2)
        public BigDecimal saldoInicial;
    }

    /** Usado por transferencias-service para debitar, acreditar o revertir. */
    public static class OperacionRequest {
        @NotNull
        public UUID transferenciaId;
        @NotNull @DecimalMin(value = "0.01", message = "debe ser positivo") @Digits(integer = 13, fraction = 2)
        public BigDecimal monto;
    }

    public static class CambiarEstadoRequest {
        @NotNull @Pattern(regexp = "ACTIVA|BLOQUEADA", message = "debe ser ACTIVA o BLOQUEADA")
        public String estado;
    }

    public static class FallasRequest {
        @NotNull @Pattern(regexp = "NINGUNA|ERROR|LENTO", message = "debe ser NINGUNA, ERROR o LENTO")
        public String modo;
        public Integer demoraMs;
    }
}
