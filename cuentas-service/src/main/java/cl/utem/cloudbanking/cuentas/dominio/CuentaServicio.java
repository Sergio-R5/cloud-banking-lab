package cl.utem.cloudbanking.cuentas.dominio;

import cl.utem.cloudbanking.cuentas.api.ApiException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reglas de negocio de cuentas. Cada operacion de dinero es una TRANSACCION LOCAL:
 * 1) bloquea la fila de la cuenta (FOR UPDATE), 2) revisa si ya existe el movimiento
 * (idempotencia), 3) valida, 4) actualiza saldo e inserta el movimiento. Todo o nada.
 */
@Service
public class CuentaServicio {
    private static final Logger log = LoggerFactory.getLogger(CuentaServicio.class);
    public static final String DEBITO = "DEBITO";
    public static final String CREDITO = "CREDITO";
    public static final String REVERSO = "REVERSO";

    private final CuentaRepositorio repo;

    public CuentaServicio(CuentaRepositorio repo) {
        this.repo = repo;
    }

    @Transactional
    public Cuenta crear(String titular, BigDecimal saldoInicial) {
        Cuenta c = repo.crear(titular.trim(), saldoInicial);
        log.info("Cuenta creada id={} saldoInicial={}", c.id, c.saldo);
        return c;
    }

    @Transactional(readOnly = true)
    public Cuenta obtener(long id) {
        return repo.buscar(id).orElseThrow(() -> ApiException.noEncontrada("No existe la cuenta " + id));
    }

    @Transactional
    public Cuenta cambiarEstado(long id, String estado) {
        obtener(id);
        repo.cambiarEstado(id, estado);
        log.info("Cuenta id={} cambia a estado {}", id, estado);
        return obtener(id);
    }

    @Transactional
    public Movimiento debitar(long cuentaId, UUID transferenciaId, BigDecimal monto) {
        repo.bloquearTransferencia(transferenciaId);
        Cuenta cuenta = bloquear(cuentaId);
        Optional<Movimiento> previo = repo.buscarMovimiento(transferenciaId, DEBITO);
        if (previo.isPresent()) {
            return repetido(previo.get(), cuentaId, monto);
        }
        if ("BLOQUEADA".equals(cuenta.estado)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "CUENTA_BLOQUEADA",
                    "La cuenta origen " + cuentaId + " esta bloqueada");
        }
        if (cuenta.saldo.compareTo(monto) < 0) {
            log.info("Debito rechazado tx={} cuenta={} saldo={} monto={}", transferenciaId, cuentaId, cuenta.saldo, monto);
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "FONDOS_INSUFICIENTES",
                    "Saldo insuficiente en la cuenta " + cuentaId + " (disponible " + cuenta.saldo + ", solicitado " + monto + ")");
        }
        return aplicar(cuenta, transferenciaId, DEBITO, monto, cuenta.saldo.subtract(monto));
    }

    @Transactional
    public Movimiento acreditar(long cuentaId, UUID transferenciaId, BigDecimal monto) {
        repo.bloquearTransferencia(transferenciaId);
        Cuenta cuenta = bloquear(cuentaId);
        Optional<Movimiento> previo = repo.buscarMovimiento(transferenciaId, CREDITO);
        if (previo.isPresent()) {
            return repetido(previo.get(), cuentaId, monto);
        }
        // Si la transferencia ya fue compensada, un credito tardio NO debe aplicarse (evita duplicar dinero).
        if (repo.buscarMovimiento(transferenciaId, REVERSO).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "TRANSFERENCIA_COMPENSADA",
                    "La transferencia " + transferenciaId + " ya fue compensada; no se acredita");
        }
        if ("BLOQUEADA".equals(cuenta.estado)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "CUENTA_BLOQUEADA",
                    "La cuenta destino " + cuentaId + " esta bloqueada");
        }
        return aplicar(cuenta, transferenciaId, CREDITO, monto, cuenta.saldo.add(monto));
    }

    /** Compensacion: devuelve a la cuenta origen un debito ya realizado. */
    @Transactional
    public Movimiento revertir(long cuentaId, UUID transferenciaId, BigDecimal monto) {
        repo.bloquearTransferencia(transferenciaId);
        Cuenta cuenta = bloquear(cuentaId);
        Optional<Movimiento> previo = repo.buscarMovimiento(transferenciaId, REVERSO);
        if (previo.isPresent()) {
            return repetido(previo.get(), cuentaId, monto);
        }
        if (repo.buscarMovimiento(transferenciaId, CREDITO).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "TRANSFERENCIA_ACREDITADA",
                    "La transferencia " + transferenciaId + " ya fue acreditada; no corresponde compensar");
        }
        Movimiento debito = repo.buscarMovimiento(transferenciaId, DEBITO).orElseThrow(() -> new ApiException(
                HttpStatus.CONFLICT, "DEBITO_NO_ENCONTRADO", "No hay debito que revertir para la transferencia " + transferenciaId));
        if (debito.cuentaId != cuentaId || debito.monto.compareTo(monto) != 0) {
            throw new ApiException(HttpStatus.CONFLICT, "REVERSO_INCONSISTENTE", "El reverso no coincide con el debito original");
        }
        return aplicar(cuenta, transferenciaId, REVERSO, monto, cuenta.saldo.add(monto));
    }

    @Transactional(readOnly = true)
    public List<Movimiento> movimientosDeTransferencia(UUID transferenciaId) {
        return repo.movimientosDeTransferencia(transferenciaId);
    }

    @Transactional(readOnly = true)
    public List<Movimiento> movimientosDeCuenta(long cuentaId) {
        obtener(cuentaId);
        return repo.movimientosDeCuenta(cuentaId);
    }

    private Cuenta bloquear(long cuentaId) {
        return repo.buscarParaActualizar(cuentaId)
                .orElseThrow(() -> ApiException.noEncontrada("No existe la cuenta " + cuentaId));
    }

    private Movimiento aplicar(Cuenta cuenta, UUID tx, String tipo, BigDecimal monto, BigDecimal nuevoSaldo) {
        repo.actualizarSaldo(cuenta.id, nuevoSaldo);
        Movimiento m = repo.insertarMovimiento(cuenta.id, tx, tipo, monto, nuevoSaldo);
        m.idempotente = false;
        log.info("{} aplicado tx={} cuenta={} monto={} saldo {} -> {}", tipo, tx, cuenta.id, monto, cuenta.saldo, nuevoSaldo);
        return m;
    }

    /** La operacion ya se hizo antes: se devuelve el mismo resultado sin volver a mover dinero. */
    private Movimiento repetido(Movimiento previo, long cuentaId, BigDecimal monto) {
        if (previo.cuentaId != cuentaId || previo.monto.compareTo(monto) != 0) {
            throw new ApiException(HttpStatus.CONFLICT, "CONFLICTO_IDEMPOTENCIA",
                    "La transferencia " + previo.transferenciaId + " ya registro un " + previo.tipo + " con otros datos");
        }
        log.info("{} repetido tx={} -> respuesta idempotente (sin mover dinero)", previo.tipo, previo.transferenciaId);
        previo.idempotente = true;
        return previo;
    }
}
