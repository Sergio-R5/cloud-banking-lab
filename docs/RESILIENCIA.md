# Resiliencia: Circuit Breaker, Timeout y Retry

Análisis y evidencias de la configuración de tolerancia a fallos implementada entre `transferencias-service` y `cuentas-service` en `transferencias-service/src/main/resources/application.yml` y `CuentasCliente.java`.

El orden de aplicación de los aspectos de Resilience4j en `CuentasCliente` es `Retry(CircuitBreaker(llamada))`, ejecutándose sobre un `RestTemplate` con timeouts explícitos.

---

## 1. Parámetros configurados y justificación

### 1.1 Timeouts HTTP (`RestTemplate`)

| Parámetro | Valor | Justificación |
| :--- | :--- | :--- |
| `app.cuentas.timeout-conexion-ms` | `1000 ms` (1 s) | Tiempo acotado para detectar rápidamente si `cuentas-service` está caído o inalcanzable a nivel de red. |
| `app.cuentas.timeout-lectura-ms` | `2000 ms` (2 s) | Evita que peticiones lentas bloqueen indefinidamente los hilos del servidor y provoquen fallas en cascada. Es holgado para una operación bancaria interna normal (milisegundos), pero suficientemente corto para disparar verificación/recuperación ante degradación (ej. falla `LENTO` de 4 s). |

### 1.2 Retry (`resilience4j.retry.instances.cuentas`)

| Parámetro | Valor | Justificación |
| :--- | :--- | :--- |
| `max-attempts` | `3` | Permite absorber fallos transitorios (microcortes de red o reinicios breves) sin extender excesivamente el tiempo total de respuesta. |
| `wait-duration` + `exponential-backoff-multiplier` | `300 ms` × `2` (`300 ms`, luego `600 ms`) | El backoff exponencial evita saturar a `cuentas-service` con ráfagas inmediatas (*retry storm*) cuando el servicio ya está degradado. |
| `ignore-exceptions` | `ErrorNegocioException`, `CallNotPermittedException` | Evita reintentar rechazos deterministas de negocio y asegura que, cuando el Circuit Breaker está en `OPEN`, la llamada falle rápido sin insistir 3 veces. |

### 1.3 Circuit Breaker (`cuentas` y `cuentasCreditos`)

Existen dos instancias: `cuentas` (para consultas, débitos, reversos y verificación de movimientos) y `cuentasCreditos` (dedicada a `acreditar`, donde se inyectan las fallas simuladas sin bloquear el resto de las operaciones críticas como el reverso/compensación).

| Parámetro | `cuentas` | `cuentasCreditos` | Justificación |
| :--- | :--- | :--- | :--- |
| `sliding-window-type` | `COUNT_BASED` | `COUNT_BASED` | Evalúa el porcentaje de error sobre las últimas *N* llamadas, independiente del volumen de tráfico por segundo en un entorno de laboratorio. |
| `sliding-window-size` / `minimum-number-of-calls` | `10` / `10` | `6` / `4` | Exige una muestra mínima antes de calcular la tasa de fallo para evitar abrir el circuito por un error aislado; `cuentasCreditos` usa una ventana más compacta para reaccionar rápido ante fallas en el abono. |
| `failure-rate-threshold` | `50 %` | `50 %` | Si al menos la mitad de las llamadas recientes fallan por causas técnicas, se considera el servicio degradado y se abre el circuito. |
| `wait-duration-in-open-state` | `15 s` | `15 s` | Mantiene el fallo rápido (*fail-fast*) durante 15 s para dar respiro a `cuentas-service` antes de reanudar tráfico de prueba. |
| `permitted-number-of-calls-in-half-open-state` | `2` | `2` | Limita el tráfico de sondeo en `HALF_OPEN` a solo 2 llamadas reales; si ambas tienen éxito, confirma la recuperación y vuelve a `CLOSED`. |
| `automatic-transition-from-open-to-half-open-enabled` | `true` | `true` | Transiciona automáticamente a `HALF_OPEN` al cumplirse los 15 s, haciendo observable el cambio de estado desde `/admin/circuit-breakers`. |

---

## 2. Por qué solo se reintentan errores técnicos y por qué es seguro

### Separación entre errores técnicos y de negocio (`CuentasCliente.java`)

* **Errores técnicos (`ErrorTecnicoException`) — SÍ se reintentan y SÍ cuentan para el Circuit Breaker:** Corresponden a `HttpServerErrorException` (códigos `5xx`, como el `503` de falla simulada) y `ResourceAccessException` (timeouts de conexión/lectura o caídas de red). Son fallos potencialmente transitorios que pueden resolverse al reintentar o que indican degradación real de infraestructura.
* **Errores de negocio (`ErrorNegocioException`) — NO se reintentan y son ignorados por el Circuit Breaker:** Corresponden a `HttpClientErrorException` (códigos `4xx`, como fondos insuficientes, cuenta inexistente o cuenta bloqueada). Son respuestas deterministas y válidas del dominio: reintentarlos no cambiará el resultado, solo desperdicia recursos y abriría falsamente el Circuit Breaker aunque `cuentas-service` esté completamente sano.

### Por qué es seguro reintentar (idempotencia por `transferenciaId`)

En sistemas distribuidos, un timeout de lectura (`2 s`) es ambiguo: el crédito o débito pudo haberse ejecutado en `cuentas-service` y haberse perdido solo la respuesta HTTP.

En `CuentasCliente.operacion()`, toda operación monetaria (`debitar`, `acreditar`, `revertir`) envía el identificador único `transferenciaId` junto al monto. Como `cuentas-service` garantiza idempotencia por `transferenciaId` y tipo de movimiento, si un reintento vuelve a enviar una operación que ya se aplicó en el intento anterior, el servicio reconoce el movimiento existente y devuelve el mismo resultado sin duplicar cargos ni abonos. Además, ante un fallo definitivo o timeout agotado, el orquestador verifica los movimientos reales vía `GET /movimientos?transferenciaId=...` antes de decidir si compensa o confirma la transferencia.

---

## 3. Evidencias de ejecución

### 3.1 Logs de reintentos ante falla simulada (`modo: ERROR` -> HTTP 503)

Al activar el modo `ERROR` en `FallasSimuladas`, cada intento de crédito recibe `503 Service Unavailable`. Como `Retry` envuelve a `CircuitBreaker`:
1. La primera transferencia ejecuta los **3 intentos** configurados (con espera exponencial de `300 ms` y `600 ms`), sumando 3 fallos en `cuentasCreditos` (aún bajo el mínimo de 4 llamadas).
2. Al iniciar la segunda transferencia, el primer fallo completa el mínimo de 4 llamadas con 100 % de error y **abre el circuito** (`OPEN`), cortando los reintentos restantes con `CallNotPermittedException` y ejecutando la compensación.

```text
transferencias-1  | 17:43:16.205 INFO  [transferencias] [cid=3c70fa2b-80f9-495b-bbbe-118b5c3b9e0c] c.u.c.t.c.CuentasCliente - -> cuentas-service: acreditar (POST /cuentas/2/creditos)
transferencias-1  | 17:43:16.222 WARN  [transferencias] [cid=3c70fa2b-80f9-495b-bbbe-118b5c3b9e0c] c.u.c.t.c.CuentasCliente - <- cuentas-service error 503 al acreditar
transferencias-1  | 17:43:16.546 INFO  [transferencias] [cid=3c70fa2b-80f9-495b-bbbe-118b5c3b9e0c] c.u.c.t.c.CuentasCliente - -> cuentas-service: acreditar (POST /cuentas/2/creditos)
transferencias-1  | 17:43:16.553 WARN  [transferencias] [cid=3c70fa2b-80f9-495b-bbbe-118b5c3b9e0c] c.u.c.t.c.CuentasCliente - <- cuentas-service error 503 al acreditar
transferencias-1  | 17:43:17.154 INFO  [transferencias] [cid=3c70fa2b-80f9-495b-bbbe-118b5c3b9e0c] c.u.c.t.c.CuentasCliente - -> cuentas-service: acreditar (POST /cuentas/2/creditos)
transferencias-1  | 17:43:17.161 WARN  [transferencias] [cid=3c70fa2b-80f9-495b-bbbe-118b5c3b9e0c] c.u.c.t.c.CuentasCliente - <- cuentas-service error 503 al acreditar
```

![Activación de falla simulada](evidencias/02-1-falla-simulada-1.png)

![Primera transferencia compensada tras 3 reintentos](evidencias/02-2-falla-simulada-2.png)

![Segunda transferencia rechazada por apertura del circuito](evidencias/02-3-falla-simulada-3.png)

![Logs de reintentos y apertura del Circuit Breaker](evidencias/02-4-logs-reintentos.png)

### 3.2 Ciclo de estados del Circuit Breaker (`GET /admin/circuit-breakers`)

1. **Estado inicial (`CLOSED`):**

![CB Closed](evidencias/01-cb-closed.png)

2. **Apertura tras inyección de fallas `503` (`OPEN`):**

![CB Open](evidencias/03-cb-open.png)

3. **Transición automática tras 15 s (`HALF_OPEN`):**

![CB Half Open](evidencias/04-cb-half-open.png)

4. **Recuperación tras 2 transferencias exitosas (`CLOSED`):**

![CB Closed recuperado](evidencias/05-cb-closed-recuperado.png)