# Saga Orquestada de Transferencias

Análisis técnico de la orquestación distribuida implementada en `transferencias-service` (`SagaOrquestador.java`, `TransicionServicio.java`, `Estados.java` y `RecuperacionJob.java`) para garantizar consistencia eventual sin transacciones distribuidas (2PC) entre `transferencias-service` y `cuentas-service`.

---

## 1. Pasos de la Saga y máquina de estados

La Saga sigue el patrón de **orquestación**: `SagaOrquestador` centraliza el control de flujo y coordina las llamadas HTTP hacia `cuentas-service`, mientras que `TransicionServicio` persiste cada transición de forma atómica en PostgreSQL.

### 1.1 Estados y transiciones permitidas (`Estados.java`)

| Estado | Tipo | Significado | Transiciones válidas hacia |
| :--- | :--- | :--- | :--- |
| `PENDIENTE` | Inicial | Transferencia registrada en BD (`TransicionServicio.crearPendiente`) antes de mover dinero. | `DEBITADA`, `RECHAZADA`, `EN_REVISION` |
| `DEBITADA` | Intermedio | El débito en la cuenta origen se confirmó; resta acreditar la cuenta destino. | `COMPLETADA`, `COMPENSADA`, `EN_REVISION` |
| `EN_REVISION` | Intermedio (recuperable) | Ocurrió un fallo técnico/ambiguo que impidió confirmar el resultado o ejecutar la compensación; queda pendiente para `RecuperacionJob`. | `DEBITADA`, `COMPLETADA`, `COMPENSADA`, `RECHAZADA` |
| `COMPLETADA` | **Final** | Débito y crédito confirmados. Emite evento `TransferenciaCompletada` vía Outbox. | Ninguna |
| `RECHAZADA` | **Final** | Rechazada antes de debitar (validación, cuenta inexistente, fondos insuficientes o falla técnica previa al débito). No se movió dinero. Emite `TransferenciaRechazada`. | Ninguna |
| `COMPENSADA` | **Final** | El débito se había aplicado, el crédito falló y el dinero fue devuelto a la cuenta origen mediante un movimiento `REVERSO`. Emite `TransferenciaCompensada`. | Ninguna |

### 1.2 Flujo paso a paso (`SagaOrquestador.ejecutar`)

1. **Registro inicial (`PENDIENTE`):** `TransicionServicio.crearPendiente` inserta la transferencia y su primer registro en el historial dentro de una transacción local.
2. **Paso 1 — Validación previa (sin mover dinero):** Se invoca `obtenerCuenta` para origen y destino.
   * Si `cuentas-service` devuelve un error de negocio (`ErrorNegocioException`, HTTP `4xx`, p. ej. `CUENTA_NO_EXISTE`), pasa a `RECHAZADA`.
   * Si hay un error técnico (`RuntimeException`), pasa a `RECHAZADA` con código `SERVICIO_CUENTAS_NO_DISPONIBLE` de forma segura, ya que aún no se tocó saldo.
3. **Paso 2 — Débito en cuenta origen (`DEBITADA`):** Se invoca `cuentas.debitar(cuentaOrigen, txId, monto)`.
   * Éxito: transiciona a `DEBITADA`.
   * Error de negocio (p. ej. `FONDOS_INSUFICIENTES` o `CUENTA_BLOQUEADA`): transiciona a `RECHAZADA`.
   * Error técnico (resultado ambiguo): consulta `GET /movimientos?transferenciaId={id}` (`verificar`).
     * Si `cuentas-service` no responde: pasa a `EN_REVISION`.
     * Si no existe movimiento `DEBITO`: pasa a `RECHAZADA` (`SERVICIO_CUENTAS_NO_DISPONIBLE`).
     * Si existe `DEBITO`: confirma el avance a `DEBITADA` (`CONFIRMADA_TRAS_VERIFICAR`) y continúa al paso 3.
4. **Paso 3 — Crédito en cuenta destino (`COMPLETADA` o compensación):** Se ejecuta `acreditarOCompensar`.
   * Éxito: transiciona a `COMPLETADA`.
   * Error de negocio definitivo (p. ej. cuenta destino `BLOQUEADA`): dispara `compensar` (`POST /cuentas/{origen}/reversos`). Si el reverso se aplica, termina en `COMPENSADA`.
   * Error técnico (timeout, `5xx` tras reintentos o Circuit Breaker abierto): **verifica primero** los movimientos reales antes de decidir si confirma (`COMPLETADA`) o compensa (`COMPENSADA`), o si deriva a `EN_REVISION`.

### 1.3 Garantías de persistencia (`TransicionServicio.java`)

Cada llamada a `TransicionServicio.cambiar` corre en una `@Transactional` local y protege tres invariantes:

* **Validación estricta de máquina de estados:** rechaza con `IllegalStateException` cualquier transición no declarada en `Estados.PERMITIDAS`.
* **Control de concurrencia optimista:** `repo.actualizarEstado(id, estadoActual, nuevoEstado, ...)` solo actualiza si el estado en BD no cambió en paralelo (evita colisiones si el request HTTP y `RecuperacionJob` actúan sobre la misma transferencia).
* **Transactional Outbox:** en la **misma transacción** que actualiza el estado y escribe el historial, si el nuevo estado es final (`Estados.esFinal`), inserta el evento (`TransferenciaCompletada`, `TransferenciaRechazada` o `TransferenciaCompensada`) en la tabla `outbox`. Así nunca queda un estado final sin evento ni un evento publicado sin su estado persistido.

---

## 2. Por qué se verifica antes de compensar ante un timeout ambiguo

En una llamada HTTP entre microservicios, un **timeout de lectura** (2 s en `CuentasCliente`) o un corte de red es **ambiguo**: el orquestador sabe que no recibió respuesta a tiempo, pero **no sabe** si la operación falló antes de llegar a `cuentas-service` o si **sí se ejecutó en base de datos** y solo se perdió o demoró la respuesta (exactamente lo que simula el modo `LENTO` de 4 s).

Si el orquestador compensara a ciegas tras un timeout en el crédito:
* **Doble acreditación / creación de dinero:** si el crédito sí alcanzó a aplicarse en la cuenta destino y además se revierte el débito en la cuenta origen, ambos clientes terminan con el dinero.
* **Inconsistencia contable irreconciliable:** los saldos reales de `cuentas-service` contradirían el estado `COMPENSADA` en `transferencias-service`.

Para evitarlo, `SagaOrquestador` aplica una **doble barrera de seguridad**:

1. **Verificación activa previa (`verificar`):** ante cualquier `RuntimeException` en `acreditar` (y también en `debitar`), consulta la fuente de verdad (`GET /movimientos?transferenciaId={txId}`).
   * Si ya figura `CREDITO`: **no compensa**; finaliza en `COMPLETADA` con `codigoMotivo = CONFIRMADA_TRAS_VERIFICAR`.
   * Si no figura `CREDITO`: recién ahí invoca `compensar` (`revertir`).
   * Si tampoco logra consultar `/movimientos`: no adivina; pasa a `EN_REVISION` para que el job de recuperación resuelva cuando vuelva el servicio.
2. **Defensa de última milla en `compensar()`:** incluso si el crédito lento terminara de impactar en el instante exacto entre la verificación y el reverso, `cuentas-service` rechaza el reverso con `TRANSFERENCIA_ACREDITADA`. Al recibir ese código, `SagaOrquestador.compensar()` evita fallar y marca la transferencia como `COMPLETADA` (`CONFIRMADA_TRAS_VERIFICAR`).

---

## 3. Cómo funciona el job de recuperación (`RecuperacionJob.java`)

`RecuperacionJob` garantiza la convergencia eventual cuando una Saga queda interrumpida a mitad de camino (caída del proceso `transferencias-service`, `cuentas-service` no disponible al compensar, timeouts sin poder verificar o Circuit Breaker abierto).

### Configuración (`application.yml` y `RecuperacionJob.java`)

* **Frecuencia (`@Scheduled`):** `initialDelay = 15000` (15 s al arranque) y `fixedDelayString = "${app.recuperacion.intervalo-ms}"` (`10000 ms` = cada 10 s desde que termina la ejecución anterior).
* **Ventana de antigüedad (`app.recuperacion.antiguedad-segundos`):** `20 s`. Solo selecciona transferencias en `PENDIENTE`, `DEBITADA` o `EN_REVISION` que lleven más de 20 s sin actualizarse, evitando interferir con transferencias activas en vuelo.
* **Tamaño de lote y aislamiento:** consulta hasta `10` registros por ciclo (`repo.porRecuperar(20, 10)`), restaura el `correlationId` original en `MDC` (`cid`) para mantener trazabilidad en logs y captura `RuntimeException` por transferencia para que un fallo puntual no detenga el lote.
* **Concurrencia con Outbox:** `spring.task.scheduling.pool.size = 2` permite que `RecuperacionJob` y `OutboxPublicador` corran en paralelo sin bloquearse mutuamente.

### Lógica de reconciliación (`SagaOrquestador.reanudar`)

Para cada transferencia rezagada, el orquestador consulta los movimientos reales en `cuentas-service` y resuelve según este orden estricto de prioridad:

1. Si estaba en `PENDIENTE`, primero la marca `EN_REVISION` (`REQUIERE_VERIFICACION`).
2. Si `cuentas-service` sigue caído, ejecuta `registrarRevision` (incrementa `intentosRecuperacion` y la mantiene en `EN_REVISION` para el próximo ciclo).
3. Si existe `REVERSO` -> finaliza en `COMPENSADA` (`RECUPERADA`).
4. Si existe `CREDITO` -> finaliza en `COMPLETADA` (`RECUPERADA`).
5. Si existe `DEBITO` -> asegura estado `DEBITADA` (`RECUPERADA`) y reintenta `acreditarOCompensar(t)` (completa el crédito o compensa si falla definitivamente).
6. Si no existe ningún movimiento y estaba en `EN_REVISION` -> finaliza en `RECHAZADA` (`RECUPERADA`).
7. Cualquier otra combinación anómala (p. ej. `DEBITADA` en BD sin movimiento `DEBITO` en cuentas) -> permanece en `EN_REVISION` para intervención manual.

---

## 4. Revisión y mejora de mensajes de error y códigos HTTP

Se auditaron `TransferenciasController.java`, `CuentasController.java` y `ManejadorErrores.java`.

### 4.1 Mapeo de códigos HTTP de la Saga (`TransferenciasController.estadoHttp`)

| Estado / Escenario | Código HTTP | Semántica |
| :--- | :--- | :--- |
| `COMPLETADA` | `201 Created` | Transferencia procesada y acreditada (con header `Location` e `Idempotent-Replayed`). |
| `COMPENSADA` | `200 OK` | La solicitud fue procesada, falló el crédito y el débito se revirtió correctamente. |
| `PENDIENTE` / `DEBITADA` / `EN_REVISION` | `202 Accepted` | Transferencia aceptada pero aún en resolución o pendiente de `RecuperacionJob`. |
| Validación / formato / falta `Idempotency-Key` | `400 Bad Request` | Error del cliente en cuerpo, parámetros o cabeceras requeridas. |
| `RECHAZADA` por `CUENTA_NO_EXISTE` | `404 Not Found` | Cuenta origen o destino inexistente. |
| Reutilización de `Idempotency-Key` con distinto payload | `409 Conflict` | Conflicto de idempotencia. |
| `RECHAZADA` por regla de dominio (`FONDOS_INSUFICIENTES`, `CUENTA_BLOQUEADA`) | `422 Unprocessable Entity` | Petición válida sintácticamente pero rechazada por reglas de negocio. |
| `RECHAZADA` por `SERVICIO_CUENTAS_NO_DISPONIBLE` | `503 Service Unavailable` | Falla técnica en `cuentas-service` antes de debitar. |

### 4.2 Mejoras aplicadas en `transferencias-service`

* **Manejo explícito de errores HTTP en `ManejadorErrores.java`:** se añadieron handlers dedicados para `HttpRequestMethodNotSupportedException` (`405 Method Not Allowed`), `HttpMediaTypeNotSupportedException` (`415 Unsupported Media Type`) y `MissingServletRequestParameterException` (`400 Bad Request`), evitando que respondan `500 Internal Server Error`.
* **Mensajes de error más descriptivos:** se separó `MethodArgumentTypeMismatchException` para indicar el nombre exacto del parámetro inválido (p. ej. UUID mal formado) y se unificaron al español las validaciones de `CrearTransferenciaRequest` (`cuentaOrigen`, `cuentaDestino`, `monto`).
* **Trazabilidad en respuestas de error:** se incorporó el campo `correlationId` (desde `MDC`) en el payload de error cuando está presente, facilitando la correlación con los logs del gateway y de los microservicios.

## 5. Resultados de pruebas unitarias (`mvn verify`)

Ejecución de `mvn verify` validando `CuentaServicioTest` y `SagaOrquestadorTest`:

```text
[INFO] Running cl.utem.cloudbanking.cuentas.CuentaServicioTest
[INFO] Tests run: 5, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.535 s - in cl.utem.cloudbanking.cuentas.CuentaServicioTest
[INFO] Results:
[INFO] Tests run: 5, Failures: 0, Errors: 0, Skipped: 0
[INFO] Running cl.utem.cloudbanking.transferencias.saga.SagaOrquestadorTest
[INFO] Tests run: 6, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.633 s - in cl.utem.cloudbanking.transferencias.saga.SagaOrquestadorTest
[INFO] Results:
[INFO] Tests run: 6, Failures: 0, Errors: 0, Skipped: 0
[INFO] Reactor Summary for Cloud Banking Lab 1.0.0:
[INFO] Cloud Banking Lab .................................. SUCCESS [  0.002 s]
[INFO] cuentas-service .................................... SUCCESS [  3.711 s]
[INFO] transferencias-service ............................. SUCCESS [  1.812 s]
[INFO] gateway ............................................ SUCCESS [  0.331 s]
[INFO] BUILD SUCCESS
[INFO] Total time:  6.416 s 
```