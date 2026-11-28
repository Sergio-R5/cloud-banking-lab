package cl.utem.cloudbanking.transferencias.saga;

import java.util.Map;
import java.util.Set;

/**
 * Maquina de estados de la Saga de transferencia.
 *
 *  PENDIENTE --debito ok--> DEBITADA --credito ok--> COMPLETADA
 *      |                        |
 *      |                        +--credito falla definitivamente--> (reverso) --> COMPENSADA
 *      +--fondos insuficientes / cuenta invalida--> RECHAZADA
 *  Cualquier resultado ambiguo que no se puede verificar --> EN_REVISION (lo retoma el job de recuperacion)
 */
public final class Estados {
    public static final String PENDIENTE = "PENDIENTE";
    public static final String DEBITADA = "DEBITADA";
    public static final String COMPLETADA = "COMPLETADA";
    public static final String RECHAZADA = "RECHAZADA";
    public static final String COMPENSADA = "COMPENSADA";
    public static final String EN_REVISION = "EN_REVISION";

    private static final Map<String, Set<String>> PERMITIDAS = Map.of(
            PENDIENTE, Set.of(DEBITADA, RECHAZADA, EN_REVISION),
            DEBITADA, Set.of(COMPLETADA, COMPENSADA, EN_REVISION),
            EN_REVISION, Set.of(DEBITADA, COMPLETADA, COMPENSADA, RECHAZADA),
            COMPLETADA, Set.of(),
            RECHAZADA, Set.of(),
            COMPENSADA, Set.of());

    private Estados() { }

    public static boolean esFinal(String estado) {
        return COMPLETADA.equals(estado) || RECHAZADA.equals(estado) || COMPENSADA.equals(estado);
    }

    public static boolean transicionValida(String desde, String hacia) {
        return PERMITIDAS.getOrDefault(desde, Set.of()).contains(hacia);
    }
}
