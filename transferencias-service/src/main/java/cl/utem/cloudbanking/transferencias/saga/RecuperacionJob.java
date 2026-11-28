package cl.utem.cloudbanking.transferencias.saga;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Recupera sagas que quedaron a medio camino (servicio caido, timeout ambiguo, circuito
 * abierto o caida de este mismo servicio). Cada cierto tiempo revisa las transferencias
 * en PENDIENTE / DEBITADA / EN_REVISION y las termina segun los movimientos reales.
 */
@Component
public class RecuperacionJob {
    private static final Logger log = LoggerFactory.getLogger(RecuperacionJob.class);

    private final TransferenciaRepositorio repo;
    private final SagaOrquestador saga;
    private final int antiguedadSegundos;

    public RecuperacionJob(TransferenciaRepositorio repo, SagaOrquestador saga,
                           @Value("${app.recuperacion.antiguedad-segundos}") int antiguedadSegundos) {
        this.repo = repo;
        this.saga = saga;
        this.antiguedadSegundos = antiguedadSegundos;
    }

    @Scheduled(fixedDelayString = "${app.recuperacion.intervalo-ms}", initialDelay = 15000)
    public void recuperar() {
        List<Transferencia> pendientes = repo.porRecuperar(antiguedadSegundos, 10);
        for (Transferencia t : pendientes) {
            MDC.put("cid", t.correlationId == null ? "recuperacion" : t.correlationId);
            try {
                Transferencia r = saga.reanudar(t);
                log.info("RECUPERACION tx={} termino en estado {}", r.id, r.estado);
            } catch (RuntimeException e) {
                log.warn("RECUPERACION tx={} no se pudo completar: {}", t.id, e.getMessage());
            } finally {
                MDC.remove("cid");
            }
        }
    }
}
