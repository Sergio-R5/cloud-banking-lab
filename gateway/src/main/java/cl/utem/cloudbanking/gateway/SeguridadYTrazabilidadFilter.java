package cl.utem.cloudbanking.gateway;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Filtro global del punto de entrada unico:
 *  1. Bloquea las rutas INTERNAS de cuentas-service (debitos, creditos, reversos, movimientos):
 *     solo transferencias-service puede mover dinero, nunca un cliente externo.
 *  2. Exige X-Admin-Token en /admin/** (si no hay token configurado, /admin queda cerrado).
 *  3. Genera/propaga X-Correlation-Id y registra cada solicitud con su estado y duracion.
 */
@Component
public class SeguridadYTrazabilidadFilter implements GlobalFilter, Ordered {
    private static final Logger log = LoggerFactory.getLogger(SeguridadYTrazabilidadFilter.class);
    private static final String CID = "X-Correlation-Id";
    private static final Pattern RUTAS_INTERNAS =
            Pattern.compile("^/cuentas/[^/]+/(debitos|creditos|reversos)/?$|^/movimientos.*");

    private final String adminToken;

    public SeguridadYTrazabilidadFilter(@Value("${app.admin-token:}") String adminToken) {
        this.adminToken = adminToken;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest req = exchange.getRequest();
        String ruta = req.getPath().value();
        String metodo = String.valueOf(req.getMethodValue());

        if (RUTAS_INTERNAS.matcher(ruta).matches()) {
            log.warn("BLOQUEADO acceso externo a ruta interna {} {}", metodo, ruta);
            return responder(exchange, HttpStatus.FORBIDDEN, "RUTA_INTERNA",
                    "Esta operacion solo puede invocarla transferencias-service");
        }
        if (ruta.startsWith("/admin")) {
            String token = req.getHeaders().getFirst("X-Admin-Token");
            if (adminToken.isBlank() || token == null || !iguales(token, adminToken)) {
                log.warn("BLOQUEADO acceso a {} sin X-Admin-Token valido", ruta);
                return responder(exchange, HttpStatus.UNAUTHORIZED, "NO_AUTORIZADO", "Se requiere X-Admin-Token valido");
            }
        }

        String cid = req.getHeaders().getFirst(CID);
        if (cid == null || cid.isBlank() || cid.length() > 64) {
            cid = UUID.randomUUID().toString();
        }
        final String correlationId = cid;
        ServerHttpRequest conCid = req.mutate().headers(h -> {
            h.set(CID, correlationId);
            h.remove("X-Admin-Token"); // el token no viaja a los servicios internos
        }).build();
        exchange.getResponse().getHeaders().set(CID, correlationId);
        long inicio = System.currentTimeMillis();

        return chain.filter(exchange.mutate().request(conCid).build()).doFinally(s -> log.info("[cid={}] {} {} -> {} ({} ms)",
                correlationId, metodo, ruta, exchange.getResponse().getRawStatusCode(), System.currentTimeMillis() - inicio));
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    /** Comparacion en tiempo constante (evita ataques de tiempo sobre el token). */
    private static boolean iguales(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    private Mono<Void> responder(ServerWebExchange exchange, HttpStatus status, String codigo, String mensaje) {
        ServerHttpResponse res = exchange.getResponse();
        res.setStatusCode(status);
        res.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        String json = "{\"error\":\"" + codigo + "\",\"mensaje\":\"" + mensaje + "\"}";
        DataBuffer buffer = res.bufferFactory().wrap(json.getBytes(StandardCharsets.UTF_8));
        return res.writeWith(Mono.just(buffer));
    }
}
