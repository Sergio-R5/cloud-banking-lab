package cl.utem.cloudbanking.cuentas;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cl.utem.cloudbanking.cuentas.api.ApiException;
import cl.utem.cloudbanking.cuentas.dominio.Cuenta;
import cl.utem.cloudbanking.cuentas.dominio.CuentaRepositorio;
import cl.utem.cloudbanking.cuentas.dominio.CuentaServicio;
import cl.utem.cloudbanking.cuentas.dominio.Movimiento;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CuentaServicioTest {
    private CuentaRepositorio repo;
    private CuentaServicio servicio;
    private final UUID tx = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        repo = mock(CuentaRepositorio.class);
        servicio = new CuentaServicio(repo);
    }

    private Cuenta cuenta(long id, String saldo, String estado) {
        Cuenta c = new Cuenta();
        c.id = id;
        c.titular = "Cuenta ficticia " + id;
        c.saldo = new BigDecimal(saldo);
        c.estado = estado;
        return c;
    }

    private Movimiento mov(long cuentaId, String tipo, String monto) {
        Movimiento m = new Movimiento();
        m.cuentaId = cuentaId;
        m.transferenciaId = tx;
        m.tipo = tipo;
        m.monto = new BigDecimal(monto);
        return m;
    }

    @Test
    void debitoConFondosSuficientesDescuentaSaldo() {
        when(repo.buscarParaActualizar(1L)).thenReturn(Optional.of(cuenta(1, "1000", "ACTIVA")));
        when(repo.buscarMovimiento(tx, "DEBITO")).thenReturn(Optional.empty());
        when(repo.insertarMovimiento(anyLong(), any(), anyString(), any(), any())).thenReturn(mov(1, "DEBITO", "300"));

        servicio.debitar(1, tx, new BigDecimal("300"));

        verify(repo).actualizarSaldo(1L, new BigDecimal("700"));
    }

    @Test
    void debitoSinFondosEsRechazadoYNoTocaElSaldo() {
        when(repo.buscarParaActualizar(1L)).thenReturn(Optional.of(cuenta(1, "100", "ACTIVA")));
        when(repo.buscarMovimiento(tx, "DEBITO")).thenReturn(Optional.empty());

        ApiException e = assertThrows(ApiException.class, () -> servicio.debitar(1, tx, new BigDecimal("500")));

        assertEquals("FONDOS_INSUFICIENTES", e.getCodigo());
        verify(repo, never()).actualizarSaldo(anyLong(), any());
    }

    @Test
    void debitoRepetidoEsIdempotente() {
        when(repo.buscarParaActualizar(1L)).thenReturn(Optional.of(cuenta(1, "700", "ACTIVA")));
        when(repo.buscarMovimiento(tx, "DEBITO")).thenReturn(Optional.of(mov(1, "DEBITO", "300")));

        Movimiento m = servicio.debitar(1, tx, new BigDecimal("300"));

        assertTrue(m.idempotente);
        verify(repo, never()).actualizarSaldo(anyLong(), any());
    }

    @Test
    void creditoTardioDespuesDeCompensarEsRechazado() {
        when(repo.buscarParaActualizar(2L)).thenReturn(Optional.of(cuenta(2, "0", "ACTIVA")));
        when(repo.buscarMovimiento(tx, "CREDITO")).thenReturn(Optional.empty());
        when(repo.buscarMovimiento(tx, "REVERSO")).thenReturn(Optional.of(mov(1, "REVERSO", "300")));

        ApiException e = assertThrows(ApiException.class, () -> servicio.acreditar(2, tx, new BigDecimal("300")));

        assertEquals("TRANSFERENCIA_COMPENSADA", e.getCodigo());
    }

    @Test
    void creditoACuentaBloqueadaEsRechazado() {
        when(repo.buscarParaActualizar(2L)).thenReturn(Optional.of(cuenta(2, "0", "BLOQUEADA")));
        when(repo.buscarMovimiento(any(), anyString())).thenReturn(Optional.empty());

        ApiException e = assertThrows(ApiException.class, () -> servicio.acreditar(2, tx, new BigDecimal("300")));

        assertEquals("CUENTA_BLOQUEADA", e.getCodigo());
    }
}
