# Informe de mejoras — respuesta a la revisión del 04-12-2026

Equipo: Ulises Estepa (PM), Maximiliano Rubio (Backend), Sergio Rubio (Cloud Security), Martín Vera (Base de datos).

Este documento responde, punto por punto, las oportunidades de mejora señaladas por el profesor. Cada afirmación
técnica o económica se respalda con **mediciones reproducibles** del repositorio. Las tareas de código se registraron
como issues ([#31](https://github.com/Sergio-R5/cloud-banking-lab/issues/31) a [#34](https://github.com/Sergio-R5/cloud-banking-lab/issues/34)).

| Observación del profesor | Qué hicimos | Evidencia |
|---|---|---|
| API Gateway: propósito y justificación | Sección 1: problema que resuelve, responsabilidades, alternativas con costo y **latencia medida** que agrega | §1, `scripts/carga.py --comparar-directo` |
| Concurrencia sobre una misma cuenta | Demo en vivo (paso 13) y prueba de carga con **miles** de transferencias simultáneas sobre una sola cuenta | §2, `scripts/demo.sh`, `scripts/carga.py` |
| Idempotencia | Demo en vivo (paso 14) y **cientos** de solicitudes en paralelo con la misma clave | §3 |
| Pocas transacciones (< 200) | Prueba de carga de **miles** de transacciones en CI y en AWS; benchmark de **90.000 operaciones** | §4 |
| Comparación con Python | Prototipo FastAPI equivalente y **benchmark** en igualdad de condiciones (1 y 2 vCPU) | §5, `benchmark/` |
| Dinero y rendimiento | Comparación de costo mensual de 5 arquitecturas con precios de AWS y el rendimiento medido | §6 |
| Presentación y lenguaje corporal | Guía de ensayo por rol | §7 |

---

## 1. API Gateway: propósito, funcionamiento y justificación

### Qué problema resuelve
Sin gateway, el cliente tendría que conocer la dirección de **cada** microservicio, y los endpoints internos que
mueven dinero (`/cuentas/{id}/debitos`, `/creditos`, `/reversos`) quedarían expuestos a Internet: cualquiera podría
acreditarse dinero sin pasar por la Saga. Además, cada servicio tendría que repetir la seguridad y la trazabilidad.

### Responsabilidades (implementadas en `gateway/`)
| Responsabilidad | Cómo | Beneficio |
|---|---|---|
| **Entrada única** | Un solo puerto público (80 en AWS); enruta `/cuentas/**` y `/transferencias/**` | El cliente conoce una sola URL; los servicios pueden moverse o escalar sin que el cliente cambie |
| **Ocultar lo interno** | Regla global: `/cuentas/{id}/debitos\|creditos\|reversos` y `/movimientos` → **403** | Solo el orquestador puede mover dinero |
| **Seguridad centralizada** | `/admin/**` exige `X-Admin-Token` (comparación en tiempo constante) y el token no viaja a los servicios | Un único lugar para controles de acceso |
| **Trazabilidad** | Genera/propaga `X-Correlation-Id` y registra método, ruta, estado y duración | Una transferencia se sigue en los logs de todos los servicios (`cid`) |
| **Aislamiento de red** | En Docker/AWS solo el gateway publica puerto; servicios y BD quedan en la red interna | Menor superficie de ataque |

### Por qué Spring Cloud Gateway y no otra opción
| Alternativa | Ventajas | Desventajas | Costo mensual adicional (us-east-1) |
|---|---|---|---|
| **Spring Cloud Gateway** (elegido) | Mismo lenguaje/stack del equipo; filtros en Java (bloqueo de rutas, token, correlation id) versionados con el código; corre en la misma EC2 | Una JVM más (~150–200 MiB de RAM) | Sin otro recurso AWS; consume CPU/RAM de la EC2 |
| Nginx | Muy liviano (~10 MiB) | Reglas en otro lenguaje de configuración; cabeceras y reglas básicas son configurables; controles avanzados dependen del mecanismo | USD 0 |
| Amazon API Gateway (HTTP API) | Administrado, escala solo, throttling y autorizadores | No puede alcanzar servicios en la red interna de Docker sin VPC Link + balanceador | Solicitudes + integración privada (ALB, NLB o Cloud Map), red y tráfico |
| Application Load Balancer | TLS con ACM, health checks, alta disponibilidad | No aplica lógica (token, correlation id) | ~USD 16,4 + LCU + 2 IPv4 (~USD 7,3) |

**Costo de rendimiento medido del gateway (EC2 real, 5.000 lecturas por camino):**

| Camino | Sol/s | p50 (ms) | p95 (ms) | p99 (ms) |
|---|---|---|---|---|
| Cliente → cuentas-service (directo, sin gateway) | 1.219 | 10,7 | 28,5 | 41,1 |
| Cliente → **gateway** → cuentas-service | 709 | 20,5 | 40,3 | 53,4 |
| **Costo del gateway** | | **+9,8 ms** | +11,8 ms | +12,3 ms |

Medido dentro de EC2 con el generador compartiendo CPU. La diferencia de mediana fue 9,8 ms. No aísla una cota universal ni se divide por la latencia de una transferencia medida en condiciones distintas. Elegimos controles centralizados y rutas internas ocultas; la JVM consume CPU/RAM aunque no se contrate otro recurso AWS.

---

## 2. Concurrencia: muchos usuarios sobre la misma cuenta

### Mecanismos
1. **`SELECT ... FOR UPDATE`** sobre la fila de la cuenta: los débitos concurrentes de una misma cuenta se **serializan**;
   cada uno ve el saldo ya actualizado por el anterior.
2. **Advisory lock por transferencia** (`pg_advisory_xact_lock`): serializa débito, crédito y reverso de una misma
   transferencia aunque toquen cuentas distintas.
3. **`CHECK (saldo >= 0)`** en la tabla: última barrera; aunque hubiera un error de lógica, la base de datos rechaza un saldo negativo.
4. **Transacción local**: actualizar el saldo e insertar el movimiento ocurren juntos o no ocurren.

### Evidencia
| Prueba | Configuración | Resultado |
|---|---|---|
| Demo en vivo, paso 13 (`scripts/demo.sh`) | 100 transferencias simultáneas de 100 desde una cuenta con 5.000 | **Exactamente 50 completadas y 50 rechazadas**; saldo final 0, destino 5.000 |
| Prueba de carga en CI (`scripts/carga.py`) | **1.000** transferencias simultáneas desde una cuenta que alcanza para 500 | 500 completadas, 500 rechazadas por fondos; saldo 0; dinero conservado |
| Benchmark (Java y Python) | **2.000** solicitudes de débito con concurrencia limitada sobre una cuenta que alcanza para 1.000 | Exactamente 1.000 débitos y saldo 0 en ambas implementaciones |
| Prueba de carga en AWS (§4) | **2.000** solicitudes de transferencia con 48 clientes concurrentes desde una cuenta que alcanza para 1.000 | Exactamente 1.000 completadas y 1.000 rechazadas; saldo origen 0, destino 100.000 |

---

## 3. Idempotencia: una transferencia nunca se procesa dos veces

### Tres niveles
| Nivel | Dónde | Qué evita |
|---|---|---|
| `Idempotency-Key` + hash de la solicitud (`UNIQUE`) | transferencias-service | Que un reintento del cliente cree otra transferencia; si la clave llega con otros datos → **409** |
| `UNIQUE (transferencia_id, tipo)` en movimientos | cuentas-service | Que un reintento interno (Retry) debite o acredite dos veces |
| `event_id UNIQUE` + `ON CONFLICT DO NOTHING` | consumidor SQS | Que un mensaje entregado dos veces genere dos notificaciones |

### Evidencia
| Prueba | Configuración | Resultado |
|---|---|---|
| Demo en vivo, paso 14 | 30 solicitudes **en paralelo** con la misma clave | Las 30 respuestas tienen **el mismo id**; **1 solo débito** en la cuenta |
| Carga en CI, escenario 4a | **300** solicitudes en paralelo con la misma clave | 1 procesada realmente, 299 respuestas idempotentes; el dinero se movió una vez |
| Carga en CI, escenario 4b | 100 claves × 5 repeticiones mezcladas (500 solicitudes) | Exactamente 100 transferencias; se debitó 100 × 10, no 500 × 10 |
| Benchmark | **500** débitos en paralelo con el mismo `transferenciaId` | 1 débito real (201) y 499 respuestas idempotentes (200), en Java y en Python |

---

## 4. Pruebas a escala (miles de transacciones)

`scripts/carga.py` (biblioteca estándar de Python, reproducible) ejecuta todo a través del gateway y verifica al final
que **la suma de saldos se conserva** y que **ninguna cuenta queda negativa**.

### En CI (GitHub Actions, entorno Docker completo) — 09-12-2026
**4.800 solicitudes de transferencia (7.800 solicitudes HTTP), 14/14 verificaciones correctas.**
Dinero conservado: 204 cuentas, total inicial 2.150.000 = total final 2.150.000, 0 saldos negativos.

| Escenario | Solicitudes | Sol/s | p50 (ms) | p95 (ms) | p99 (ms) | Resultado |
|---|---|---|---|---|---|---|
| Carga general (transferencias completas: Saga + outbox) | 3.000 | 122 | 197 | 701 | 1.026 | 3.000 COMPLETADA, 0 errores |
| Lecturas de saldo | 3.000 | 1.958 | 15 | 28 | 37 | 100 % HTTP 200 |
| Cuenta caliente | 1.000 | 197 | 95 | 486 | 691 | 500 / 500 exactas |
| Idempotencia misma clave | 300 | 1.665 | 14 | 30 | 37 | 1 transferencia |
| Idempotencia claves repetidas | 500 | 661 | 11 | 241 | 424 | 100 transferencias |

Fuente: [`carga-ci-20261209.json`](carga-ci-20261209.json).

### En AWS (EC2 t3.small real)
Generador de carga en **AWS CloudShell** (us-east-1) contra el endpoint público de la EC2 t3.small (2 vCPU, 2 GiB),
pasando por Internet, el gateway, la Saga, PostgreSQL y SQS real. Recursos muestreados en la instancia con
`docker stats` vía SSM (sin SSH).

**13.500 solicitudes de transferencia (23.500 solicitudes HTTP), 14/14 verificaciones correctas.**
Dinero conservado: 304 cuentas, total inicial 3.200.000 = total final 3.200.000, 0 saldos negativos.

| Escenario | Solicitudes | Sol/s | p50 (ms) | p95 (ms) | p99 (ms) | Resultado |
|---|---|---|---|---|---|---|
| Carga general (Saga completa) | **10.000** | 65 | 577 | 1.849 | 3.019 | 10.000 COMPLETADA, 0 errores |
| Lecturas de saldo | 10.000 | 891 | 50 | 100 | 128 | 100 % HTTP 200 |
| Cuenta caliente | 2.000 | 102 | 385 | 1.137 | 1.553 | 1.000 / 1.000 exactas, saldo 0 |
| Idempotencia misma clave | 500 | 539 | 60 | 133 | 173 | 1 transferencia (1 débito de 777) |
| Idempotencia claves repetidas | 1.000 | 278 | 55 | 906 | 1.504 | 200 transferencias exactas |

**Recursos de la EC2 durante la prueba** (CPU en % de 1 vCPU; la instancia tiene 2):

| Contenedor | CPU máx. | Memoria máx. |
|---|---|---|
| gateway | 86 % | 216 MiB |
| cuentas-service | 77 % | 283 MiB |
| transferencias-service | 76 % | 354 MiB |
| PostgreSQL | 81 % | 100 MiB |
| **Host** | ≈ 2 vCPU saturadas | 1.152 de 1.909 MiB usados, 558 disponibles, swap 23 MiB |

**Lectura:** la t3.small soporta ~65 transferencias completas por segundo (≈ 234.000 por hora) con CPU como recurso
limitante, no la memoria (quedan ~560 MiB libres). Para más rendimiento el siguiente paso es más capacidad sostenida de CPU (familia c, tras dimensionamiento; t3.medium solo duplica RAM)
o separar PostgreSQL en RDS (§6). Fuente: [`carga-aws-20261209.json`](carga-aws-20261209.json).

---

## 5. ¿Por qué Java/Spring Boot y no Python?

### Método
Implementamos en **Python 3.12 + FastAPI** un prototipo **equivalente** de las operaciones críticas de cuentas
(`benchmark/python-cuentas/app.py`): la misma lógica de integridad (advisory lock, `FOR UPDATE`, idempotencia,
`CHECK`). Ambas implementaciones corrieron **con los mismos límites de CPU y RAM**, contra el **mismo PostgreSQL**,
con el **mismo total de conexiones** a la base de datos y la **misma carga** (32 clientes, 10.000 operaciones por
escenario; 45.000 operaciones por configuración). Reproducible con `bash benchmark/run.sh` y en el workflow
*Benchmark Java vs Python*.

### Resultados (GitHub Actions, 09-12-2026)

**1 vCPU / 768 MB** — Java: Spring Boot con 1 JVM; Python: uvicorn con 2 procesos.

| Escenario | Métrica | Java / Spring Boot | Python / FastAPI |
|---|---|---|---|
| Lecturas (10.000) | sol/s | **1.418** | 1.136 |
| | p50 / p99 (ms) | **9,0** / 90,0 | 14,3 / **72,0** |
| Débitos concurrentes (10.000) | sol/s | **745** | 639 |
| | p50 / p99 (ms) | **26,6** / 161,5 | 44,3 / **91,4** |
| Cuenta caliente (2.000) | sol/s | 643 | **833** |
| Débitos duplicados (500) | sol/s | 693 | **783** |
| Recursos | Arranque | 7,4 s | **1,2 s** |
| | Memoria en reposo / bajo carga | 146 / 208 MiB | **101 / 106 MiB** |
| | Imagen | 140 MB | **64 MB** |
| Corrección | Verificaciones | 4/4 | 4/4 |

**2 vCPU / 768 MB** — Python con 4 procesos.

| Escenario | Métrica | Java / Spring Boot | Python / FastAPI |
|---|---|---|---|
| Lecturas (10.000) | sol/s | 2.910 | **2.995** |
| Débitos concurrentes (10.000) | sol/s | 810 | **1.071** |
| | p99 (ms) | 296 | **130** |
| Cuenta caliente (2.000) | sol/s | 604 | **739** |
| Recursos | Arranque | 4,6 s | **1,5 s** |
| | Memoria bajo carga | 207 MiB | **182 MiB** (crece con cada proceso) |

Detalle completo: [`benchmark/resumen-1vcpu.md`](benchmark/resumen-1vcpu.md) y [`benchmark/resumen-2vcpu.md`](benchmark/resumen-2vcpu.md).

### Interpretación honesta
- **El rendimiento es del mismo orden de magnitud.** Con 1 vCPU Java tuvo más rendimiento y mejor mediana;
  con 2 vCPU Python escaló mejor en escrituras y tuvo colas de latencia (p99) más bajas. En las escrituras el cuello
  incluye esperas de PostgreSQL, sin aislar causalmente todo el costo del lenguaje.
- **Python ganó claramente en recursos:** arranque 4–6 veces más rápido, la mitad de memoria con 1 vCPU e imagen de
  menos de la mitad. Eso importa para **escalar rápido** (autoscaling) y para **serverless**.
- **Java mantiene la memoria estable** al agregar CPU (una JVM con hilos), mientras Python necesita un proceso por
  núcleo (en CPython 3.12, el GIL limita bytecode intensivo en CPU en hilos; no la concurrencia de E/S), y su memoria crece con cada proceso.

### Por qué igual elegimos Java/Spring Boot (argumentos técnicos y económicos)
1. **Continuidad:** el proyecto y el laboratorio anterior ya usaban Java 11/Spring Boot.
2. **Integración probada:** Spring, Resilience4j, transacciones, Flyway y gateway ya están validados en conjunto. En Python hay alternativas que habría que integrar y evaluar.
3. **Montos:** BigDecimal y Decimal permiten aritmética decimal. Ambos requieren precisión, redondeo, restricciones y pruebas. El tipado estático no garantiza corrección financiera.
4. **Recursos y costo:** el benchmark compara cuentas, no dos plataformas completas. Sus límites no permiten dimensionar tareas Fargate ni concluir igualdad universal de costos.
5. **Cuándo evaluaríamos Python:** cuando memoria y arranque tengan mayor peso. Los tiempos del benchmark son de Docker y no prueban cold starts en Lambda. La comparación cubre operaciones de cuentas, no dos sistemas completos con Saga/SQS, ni igualdad universal de costos. Python también ofrece `Decimal`; los dos lenguajes requieren precisión y redondeo correctos.

## 6. Costos y comparación de despliegue

La comparación vigente está en la sección «Análisis de costos y alternativas de despliegue» del [informe](../informe/informe.tex). Supone us-east-1, Linux bajo demanda, 730 h, EBS gp3 de 20 GB y una IPv4: **base aproximada de 20,5 USD/mes más variables** (SQS, logs, S3, tráfico y CPU excedente). No es una factura observada.

La prueba breve de 65 transferencias/s no permite proyectar un mes a costo fijo. T3 Unlimited puede cobrar 0,05 USD/vCPU-h por excedente; ambas vCPU al 100% sostenido, frente a línea base 20%, ilustran unos 58,4 USD/mes adicionales una vez agotados los créditos aplicables. No es una carga mensual medida.

RDS Single-AZ no elimina el punto de falla de datos. Fargate requiere réplicas por servicio y zonas para resistir fallas; ALB añade horas, LCU e IPv4. Deben cotizarse RDS Multi-AZ y NAT/endpoints según red. Se retiran las cifras de 74–85 USD como presupuesto completo de alta disponibilidad. Lambda paga por uso; RDS/Proxy mantienen sus costos propios. El benchmark Docker no mide cold starts Lambda.

Fuentes: [T3](https://aws.amazon.com/ec2/instance-types/t3/), [IPv4](https://aws.amazon.com/vpc/pricing/), [EBS](https://aws.amazon.com/ebs/pricing/), [SQS](https://aws.amazon.com/sqs/pricing/), [ALB](https://aws.amazon.com/elasticloadbalancing/pricing/).

## 7. Presentación y lenguaje corporal

### Guion (15 min = 10 de exposición/demo + 5 de preguntas)
| Min | Quién | Qué mostrar |
|---|---|---|
| 0–1 | Ulises (PM) | Problema, objetivo y equipo; mapa de la presentación |
| 1–3 | Maxi (Backend) | Arquitectura y **API Gateway** (§1); flujo de una transferencia |
| 3–5 | Maxi + Martín | **Saga** y **demo en vivo**: exitosa, rechazada, compensada |
| 5–7 | Martín (BD) | **Concurrencia (paso 13)** e **idempotencia (paso 14)** en vivo; explicar `FOR UPDATE` |
| 7–9 | Sergio (Cloud Security) | AWS: red sin SSH, IAM 7/7, secretos, logs; **costos (§6)** y **carga en AWS (§4)** |
| 9–10 | Maxi | **Java vs Python (§5)** con la tabla del benchmark |
| 10–15 | Todos | Preguntas: responde el dueño del tema; otro complementa |

### Lenguaje corporal y seguridad al comunicar
- **De pie y orientado al público**, no a la pantalla. Leer la diapositiva de espaldas transmite inseguridad.
- **Señalar con la mano** el componente del diagrama del que se habla (gateway → servicio → base de datos) y
  **moverse hacia la pantalla** al explicar un flujo; volver al centro para concluir.
- **Gestos abiertos** (palmas visibles) y manos fuera de los bolsillos; usar los dedos para enumerar ("tres niveles de idempotencia: uno, dos, tres").
- **Frases cortas con un dato**: "100 usuarios al mismo tiempo, exactamente 50 completadas" convence más que "funciona bien".
- **Pausas** de un segundo después de un resultado importante, mirando al profesor.
- Ante una pregunta: **repetirla en voz alta**, responder con la evidencia ("lo medimos: …") y, si no se sabe, decir cómo se comprobaría.
- **Ensayar 2 veces de pie con cronómetro**; grabar un ensayo con el celular y revisarlo en equipo.

---

## Cómo reproducir
```bash
docker compose up -d --build
bash scripts/demo.sh                      # incluye pasos 13 (concurrencia) y 14 (idempotencia)
python3 scripts/carga.py --transferencias 10000 --hilos 48   # miles de transacciones + invariantes
bash benchmark/run.sh                     # Java vs Python (CPUS=2 OPS=10000 para la variante de 2 vCPU)
```
