package cl.utem.cloudbanking.transferencias.saga;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cl.utem.cloudbanking.transferencias.cliente.CuentasCliente;
import cl.utem.cloudbanking.transferencias.cliente.ErrorNegocioException;
import cl.utem.cloudbanking.transferencias.cliente.ErrorTecnicoException;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Pruebas de la logica de la Saga sin base de datos ni red (cuentas-service simulado). */
class SagaOrquestadorTest {
    private CuentasCliente cuentas;
    private SagaOrquestador saga;
    private Transferencia t;

    @BeforeEach
    void setUp() {
        cuentas = mock(CuentasCliente.class);
        TransicionServicio transicion = mock(TransicionServicio.class);
        // La transicion simulada solo cambia el estado en memoria (validando la maquina de estados)
        doAnswer(inv -> {
            Transferencia tr = inv.getArgument(0);
            String nuevo = inv.getArgument(1);
            if (!Estados.transicionValida(tr.estado, nuevo)) {
                throw new IllegalStateException(tr.estado + " -> " + nuevo);
            }
            tr.estado = nuevo;
            tr.codigoMotivo = inv.getArgument(2);
            return null;
        }).when(transicion).cambiar(any(), anyString(), any(), any());
        saga = new SagaOrquestador(cuentas, transicion);

        t = new Transferencia();
        t.id = UUID.randomUUID();
        t.cuentaOrigen = 1;
        t.cuentaDestino = 2;
        t.monto = new BigDecimal("300");
        t.estado = Estados.PENDIENTE;
    }

    @Test
    void transferenciaExitosa() {
        assertEquals(Estados.COMPLETADA, saga.ejecutar(t).estado);
        verify(cuentas).debitar(1, t.id, t.monto);
        verify(cuentas).acreditar(2, t.id, t.monto);
        verify(cuentas, never()).revertir(anyLong(), any(), any());
    }

    @Test
    void fondosInsuficientesRechazaSinCompensar() {
        when(cuentas.debitar(anyLong(), any(), any()))
                .thenThrow(new ErrorNegocioException(422, "FONDOS_INSUFICIENTES", "sin saldo"));

        Transferencia r = saga.ejecutar(t);

        assertEquals(Estados.RECHAZADA, r.estado);
        assertEquals("FONDOS_INSUFICIENTES", r.codigoMotivo);
        verify(cuentas, never()).acreditar(anyLong(), any(), any());
        verify(cuentas, never()).revertir(anyLong(), any(), any());
    }

    @Test
    void creditoRechazadoDefinitivamenteSeCompensa() {
        when(cuentas.acreditar(anyLong(), any(), any()))
                .thenThrow(new ErrorNegocioException(422, "CUENTA_BLOQUEADA", "destino bloqueada"));

        assertEquals(Estados.COMPENSADA, saga.ejecutar(t).estado);
        verify(cuentas).revertir(1, t.id, t.monto);
    }

    @Test
    void timeoutAmbiguoConCreditoAplicadoNoCompensa() {
        when(cuentas.acreditar(anyLong(), any(), any())).thenThrow(new ErrorTecnicoException("timeout", null));
        when(cuentas.tiposDeMovimiento(eq(t.id))).thenReturn(List.of("DEBITO", "CREDITO"));

        Transferencia r = saga.ejecutar(t);

        assertEquals(Estados.COMPLETADA, r.estado);
        assertEquals("CONFIRMADA_TRAS_VERIFICAR", r.codigoMotivo);
        verify(cuentas, never()).revertir(anyLong(), any(), any());
    }

    @Test
    void timeoutAmbiguoSinCreditoSeCompensa() {
        when(cuentas.acreditar(anyLong(), any(), any())).thenThrow(new ErrorTecnicoException("503", null));
        when(cuentas.tiposDeMovimiento(eq(t.id))).thenReturn(List.of("DEBITO"));

        assertEquals(Estados.COMPENSADA, saga.ejecutar(t).estado);
        verify(cuentas).revertir(1, t.id, t.monto);
    }

    @Test
    void sinPoderVerificarQuedaEnRevisionYLuegoSeRecupera() {
        when(cuentas.acreditar(anyLong(), any(), any())).thenThrow(new ErrorTecnicoException("caido", null));
        when(cuentas.tiposDeMovimiento(eq(t.id))).thenThrow(new ErrorTecnicoException("caido", null));

        assertEquals(Estados.EN_REVISION, saga.ejecutar(t).estado);

        // El servicio vuelve: el job de recuperacion reanuda y completa el credito
        doReturn(List.of("DEBITO")).when(cuentas).tiposDeMovimiento(eq(t.id));
        doReturn(null).when(cuentas).acreditar(anyLong(), any(), any());

        assertEquals(Estados.COMPLETADA, saga.reanudar(t).estado);
    }
}
