package cl.utem.cloudbanking.cuentas.dominio;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public class Cuenta {
    public long id;
    public String titular;
    public BigDecimal saldo;
    public String estado;
    public OffsetDateTime creadaEn;
}
