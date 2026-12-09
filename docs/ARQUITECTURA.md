# Arquitectura — Cloud Banking Lab

## 1. Vista general

```mermaid
flowchart LR
    C[Cliente<br/>curl / Postman] -->|"HTTPS :443 en AWS (Caddy, TLS) · HTTP :8080 en local"| GW

    subgraph EC2["AWS EC2 (subred publica, Security Group: solo 443 desde Internet)"]
        GW["gateway<br/>Spring Cloud Gateway<br/>entrada unica + X-Correlation-Id<br/>bloquea rutas internas"]
        CU["cuentas-service :8081<br/>cuentas, saldos, movimientos<br/>debito / credito / reverso idempotentes"]
        TR["transferencias-service :8082<br/>orquestador Saga<br/>Circuit Breaker + Timeout + Retry<br/>Transactional Outbox"]
        DB[("PostgreSQL<br/>esquema cuentas (cuentas_app)<br/>esquema transferencias (transferencias_app)")]
        GW --> CU
        GW --> TR
        TR -->|"REST + Resilience4j"| CU
        CU --> DB
        TR --> DB
    end

    TR -->|"publica eventos (outbox)"| Q[["Amazon SQS<br/>transferencias-eventos"]]
    Q -->|"consume (dedup por eventId)"| CU
    EC2 -. "rol IAM: sqs, ssm, logs" .-> IAM[IAM]
    EC2 -. logs .-> CW[CloudWatch Logs]
    EC2 -. evidencias .-> S3[(S3)]
    SSM[SSM Parameter Store<br/>contraseñas de BD] -.-> EC2
```

| Componente | Responsabilidad | Dueño de los datos |
|---|---|---|
| **gateway** | Punto de entrada único. Enruta, genera `X-Correlation-Id`, bloquea `/cuentas/{id}/debitos|creditos|reversos` y `/movimientos` (solo uso interno) y protege `/admin/**` con `X-Admin-Token`. | — |
| **cuentas-service** | Crear cuentas, consultar saldo, aplicar débitos/créditos/reversos con transacciones locales e idempotencia por `transferenciaId`. Consume eventos de SQS. | esquema `cuentas` |
| **transferencias-service** | Recibe transferencias (idempotencia por `Idempotency-Key`), orquesta la Saga, protege las llamadas con Circuit Breaker/Timeout/Retry, guarda eventos en el outbox y los publica en SQS. | esquema `transferencias` |
| **PostgreSQL** | Una base, **dos esquemas con usuarios distintos**: ningún servicio puede leer ni modificar las tablas del otro. | — |
| **SQS** | Cola `transferencias-eventos` (+ DLQ). En local se usa ElasticMQ (compatible con la API de SQS). | — |

## 2. Saga orquestada

```mermaid
sequenceDiagram
    autonumber
    participant Cli as Cliente
    participant T as transferencias-service (orquestador)
    participant C as cuentas-service
    participant DB as BD transferencias
    participant Q as SQS

    Cli->>T: POST /transferencias (Idempotency-Key)
    T->>DB: INSERT transferencia PENDIENTE
    T->>C: GET /cuentas/{origen}, /cuentas/{destino}
    T->>C: POST /cuentas/{origen}/debitos {transferenciaId, monto}
    alt fondos insuficientes (422)
        T->>DB: RECHAZADA + evento en outbox
    else debito OK
        T->>DB: DEBITADA
        T->>C: POST /cuentas/{destino}/creditos
        alt credito OK
            T->>DB: COMPLETADA + evento en outbox
        else rechazo definitivo (4xx, ej. cuenta bloqueada)
            T->>C: POST /cuentas/{origen}/reversos  (compensacion)
            T->>DB: COMPENSADA + evento en outbox
        else timeout / 5xx (AMBIGUO) tras 3 reintentos
            T->>C: GET /movimientos?transferenciaId=...  (VERIFICAR)
            alt el credito SI existe
                T->>DB: COMPLETADA (CONFIRMADA_TRAS_VERIFICAR)
            else el credito NO existe
                T->>C: POST /cuentas/{origen}/reversos
                T->>DB: COMPENSADA
            else no se puede verificar
                T->>DB: EN_REVISION (lo retoma el job de recuperacion)
            end
        end
    end
    T-->>Cli: respuesta con estado final
    T--)Q: publicador del outbox envia el evento
    Q--)C: consumidor registra notificacion (ignora duplicados)
```

### Estados

```mermaid
stateDiagram-v2
    [*] --> PENDIENTE
    PENDIENTE --> DEBITADA: debito OK
    PENDIENTE --> RECHAZADA: fondos insuficientes / cuenta invalida
    PENDIENTE --> EN_REVISION: resultado ambiguo
    DEBITADA --> COMPLETADA: credito OK (o verificado)
    DEBITADA --> COMPENSADA: credito fallo definitivamente -> reverso
    DEBITADA --> EN_REVISION: no se pudo verificar
    EN_REVISION --> DEBITADA: recuperacion
    EN_REVISION --> COMPLETADA: recuperacion
    EN_REVISION --> COMPENSADA: recuperacion
    EN_REVISION --> RECHAZADA: recuperacion (no se movio dinero)
    COMPLETADA --> [*]
    RECHAZADA --> [*]
    COMPENSADA --> [*]
```

**Reglas de seguridad de la compensación**
- Solo se compensa cuando el fallo es **definitivo** (4xx) o cuando se **verificó** que el crédito no existe.
- Débito, crédito y reverso son **idempotentes** (`UNIQUE (transferencia_id, tipo)`), así que reintentar es seguro.
- Un **advisory lock por transferencia** en `cuentas-service` serializa crédito y reverso de la misma transferencia; si llega un crédito tardío después del reverso, se rechaza con `TRANSFERENCIA_COMPENSADA` (no se duplica dinero), y un reverso después de un crédito se rechaza con `TRANSFERENCIA_ACREDITADA`.
- El **job de recuperación** (cada 10 s) retoma las sagas en `PENDIENTE/DEBITADA/EN_REVISION` con más de 20 s sin cambios y las termina según los movimientos reales.

## 3. Resiliencia (Resilience4j)

| Mecanismo | Configuración | Dónde |
|---|---|---|
| Timeout | conexión 1 s, lectura 2 s | `RestTemplate` de `CuentasCliente` |
| Retry | 3 intentos, backoff exponencial 300 ms → 600 ms; **solo errores técnicos** (timeout, 5xx). Nunca 4xx. | todas las llamadas a cuentas-service (son idempotentes) |
| Circuit Breaker `cuentasCreditos` | ventana 6 llamadas, mínimo 4, abre con ≥ 50 % de fallas, 15 s abierto, 2 llamadas de prueba en HALF_OPEN | llamada de **crédito** |
| Circuit Breaker `cuentas` | ventana 10, mínimo 10, 50 % | demás llamadas |

Estado visible en `GET /admin/circuit-breakers` (vía gateway con `X-Admin-Token`) y en `/actuator/circuitbreakers`.

## 4. Mensajería y Transactional Outbox

1. Al llegar a un estado final, la **misma transacción local** que actualiza `transferencias` inserta el evento en la tabla `outbox`.
2. `OutboxPublicador` (cada 2 s) toma eventos pendientes con `FOR UPDATE SKIP LOCKED`, los envía a SQS y marca `publicado_en`.
3. Si el proceso cae entre el envío y la marca, el evento se reenvía → **entrega al menos una vez**.
4. `ConsumidorEventos` (cuentas-service) inserta en `notificaciones` con `ON CONFLICT (event_id) DO NOTHING` → los **duplicados se ignoran**. El mensaje se borra de la cola solo después de procesarlo; si falla 5 veces va a la DLQ.

**Riesgo restante documentado:** si el débito queda ambiguo y la verificación indica que no existe, la transferencia se marca `RECHAZADA`; un débito extremadamente tardío (después de la verificación) no se revertiría automáticamente. En la demo solo se simulan fallas en el crédito.

## 5. Modelo de datos

```mermaid
erDiagram
    CUENTAS ||--o{ MOVIMIENTOS : tiene
    CUENTAS {
        bigint id PK
        varchar titular
        numeric saldo "CHECK saldo >= 0"
        varchar estado "ACTIVA | BLOQUEADA"
        timestamptz creada_en
    }
    MOVIMIENTOS {
        bigint id PK
        bigint cuenta_id FK
        uuid transferencia_id "UNIQUE con tipo"
        varchar tipo "DEBITO | CREDITO | REVERSO"
        numeric monto "CHECK monto > 0"
        numeric saldo_resultante
    }
    NOTIFICACIONES {
        bigint id PK
        uuid event_id "UNIQUE (dedup SQS)"
        uuid transferencia_id
        varchar tipo_evento
    }
    TRANSFERENCIAS ||--o{ TRANSFERENCIA_HISTORIAL : registra
    TRANSFERENCIAS ||--o{ OUTBOX : genera
    TRANSFERENCIAS {
        uuid id PK
        varchar idempotency_key "UNIQUE"
        varchar hash_solicitud
        bigint cuenta_origen
        bigint cuenta_destino
        numeric monto
        varchar estado
        varchar codigo_motivo
    }
    TRANSFERENCIA_HISTORIAL {
        bigint id PK
        uuid transferencia_id FK
        varchar estado_anterior
        varchar estado_nuevo
        varchar detalle
    }
    OUTBOX {
        uuid id PK "eventId"
        uuid agregado_id
        varchar tipo
        text payload
        timestamptz publicado_en "NULL = pendiente"
    }
```
`CUENTAS/MOVIMIENTOS/NOTIFICACIONES` viven en el esquema `cuentas`; `TRANSFERENCIAS/HISTORIAL/OUTBOX` en el esquema `transferencias`. No hay claves foráneas entre esquemas: la relación es por ID y se coordina con la Saga.

### Detalle del modelo y controles (Hito 2)

El diagrama muestra relaciones lógicas: `movimientos.transferencia_id`,
`notificaciones.transferencia_id`, los IDs de cuenta en `transferencias` y
`outbox.agregado_id` no son claves foráneas. Incluso la relación de `outbox`
con `transferencias` es lógica; solo `movimientos.cuenta_id` y
`transferencia_historial.transferencia_id` tienen FK en las migraciones.

| Tabla | Propósito y restricciones | Índices |
|---|---|---|
| `cuentas.cuentas` | Titular, saldo y estado; PK `id`, saldo no negativo y estado ACTIVA/BLOQUEADA. | PK automática. |
| `cuentas.movimientos` | Débito, crédito o reverso y saldo resultante; FK a cuenta, monto positivo y UNIQUE `(transferencia_id, tipo)`. | PK y UNIQUE automáticos; `idx_movimientos_cuenta` por cuenta y fecha descendente. |
| `cuentas.notificaciones` | Eventos recibidos; PK y `event_id` único para deduplicar. | PK y UNIQUE automáticos. |
| `transferencias.transferencias` | Solicitud y estado de Saga; PK UUID, clave idempotente única, monto positivo, cuentas distintas y estado permitido. | PK y UNIQUE automáticos; índices de origen y destino por fecha; parcial `idx_transferencias_por_recuperar` para estados no finales. |
| `transferencias.transferencia_historial` | Auditoría de transiciones; FK a transferencia y PK. | PK e `idx_historial_transferencia` por transferencia e ID. |
| `transferencias.outbox` | Eventos persistidos para publicación; PK `id` es el event ID. | PK e índice parcial `idx_outbox_pendientes` por creación mientras `publicado_en IS NULL`. |

Los esquemas se crean con propietarios `cuentas_app` y `transferencias_app`,
y se revocan permisos públicos de la base y del esquema `public`. Las tablas
son creadas mediante Flyway bajo el usuario y esquema de cada servicio. Son
esquemas de una misma instancia, no bases ni servidores físicamente separados.
Para comprobar los privilegios efectivos y ejecutar una lectura denegada:
`bash scripts/probar-permisos-bd.sh`. Usa `SET ROLE cuentas_app` desde una
sesión administradora local: prueba la autorización efectiva del rol, no el
proceso de autenticación con contraseña. Requiere que las migraciones hayan terminado.
