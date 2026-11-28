package cl.utem.cloudbanking.cuentas.api;

import cl.utem.cloudbanking.cuentas.api.Dtos.CambiarEstadoRequest;
import cl.utem.cloudbanking.cuentas.api.Dtos.CrearCuentaRequest;
import cl.utem.cloudbanking.cuentas.api.Dtos.FallasRequest;
import cl.utem.cloudbanking.cuentas.api.Dtos.OperacionRequest;
import cl.utem.cloudbanking.cuentas.dominio.Cuenta;
import cl.utem.cloudbanking.cuentas.dominio.CuentaServicio;
import cl.utem.cloudbanking.cuentas.dominio.Movimiento;
import cl.utem.cloudbanking.cuentas.infra.FallasSimuladas;
import cl.utem.cloudbanking.cuentas.infra.NotificacionRepositorio;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CuentasController {
    private final CuentaServicio servicio;
    private final FallasSimuladas fallas;
    private final NotificacionRepositorio notificaciones;

    public CuentasController(CuentaServicio servicio, FallasSimuladas fallas, NotificacionRepositorio notificaciones) {
        this.servicio = servicio;
        this.fallas = fallas;
        this.notificaciones = notificaciones;
    }

    // ---------- API publica (expuesta por el gateway) ----------

    @PostMapping("/cuentas")
    public ResponseEntity<Cuenta> crear(@Valid @RequestBody CrearCuentaRequest req) {
        Cuenta c = servicio.crear(req.titular, req.saldoInicial);
        return ResponseEntity.created(URI.create("/cuentas/" + c.id)).body(c);
    }

    @GetMapping("/cuentas/{id}")
    public Cuenta obtener(@PathVariable long id) {
        return servicio.obtener(id);
    }

    @GetMapping("/cuentas/{id}/saldo")
    public Map<String, Object> saldo(@PathVariable long id) {
        Cuenta c = servicio.obtener(id);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("cuentaId", c.id);
        m.put("saldo", c.saldo);
        m.put("moneda", "CLP");
        m.put("estado", c.estado);
        return m;
    }

    @GetMapping("/cuentas/{id}/movimientos")
    public List<Movimiento> movimientos(@PathVariable long id) {
        return servicio.movimientosDeCuenta(id);
    }

    /** Solo para la demo: BLOQUEADA hace fallar de forma definitiva un credito y provoca la compensacion. */
    @PutMapping("/cuentas/{id}/estado")
    public Cuenta cambiarEstado(@PathVariable long id, @Valid @RequestBody CambiarEstadoRequest req) {
        return servicio.cambiarEstado(id, req.estado);
    }

    @GetMapping("/notificaciones")
    public List<Map<String, Object>> notificaciones(@RequestParam(required = false) UUID transferenciaId) {
        return notificaciones.listar(transferenciaId);
    }

    // ---------- API interna (la usa transferencias-service) ----------

    @PostMapping("/cuentas/{id}/debitos")
    public ResponseEntity<Movimiento> debitar(@PathVariable long id, @Valid @RequestBody OperacionRequest req) {
        return respuesta(servicio.debitar(id, req.transferenciaId, req.monto));
    }

    @PostMapping("/cuentas/{id}/creditos")
    public ResponseEntity<Movimiento> acreditar(@PathVariable long id, @Valid @RequestBody OperacionRequest req) {
        fallas.antesDeAcreditar();
        return respuesta(servicio.acreditar(id, req.transferenciaId, req.monto));
    }

    @PostMapping("/cuentas/{id}/reversos")
    public ResponseEntity<Movimiento> revertir(@PathVariable long id, @Valid @RequestBody OperacionRequest req) {
        return respuesta(servicio.revertir(id, req.transferenciaId, req.monto));
    }

    /** Permite al orquestador VERIFICAR que paso con una transferencia antes de compensar. */
    @GetMapping("/movimientos")
    public List<Movimiento> movimientosDeTransferencia(@RequestParam UUID transferenciaId) {
        return servicio.movimientosDeTransferencia(transferenciaId);
    }

    // ---------- Demo de fallas ----------

    @PostMapping("/admin/fallas")
    public Map<String, Object> configurarFallas(@Valid @RequestBody FallasRequest req) {
        fallas.configurar(req.modo, req.demoraMs);
        return fallas.estado();
    }

    @GetMapping("/admin/fallas")
    public Map<String, Object> verFallas() {
        return fallas.estado();
    }

    private static ResponseEntity<Movimiento> respuesta(Movimiento m) {
        return ResponseEntity.status(Boolean.TRUE.equals(m.idempotente) ? HttpStatus.OK : HttpStatus.CREATED).body(m);
    }
}
