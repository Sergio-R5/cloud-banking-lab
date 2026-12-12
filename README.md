# Cloud Banking Lab

Simulador de transferencias bancarias **100 % ficticias** con microservicios.
Proyecto final de *Computación en la Nube (INFO8002)* — UTEM · Prof. Ignacio Briones Santander · Entrega: 11-12-2026.

**Stack:** Java 11 · Spring Boot 2.7 · Spring Cloud Gateway · Resilience4j · PostgreSQL 16 · Amazon SQS · Docker · AWS EC2

> No se usan cuentas, datos personales ni fondos reales. Todos los titulares y montos son de prueba.

## Equipo

**Equipo Alan Turing**, en reconocimiento a sus contribuciones a la historia de la computación.

| Integrante | Rol | Responsabilidad principal |
|---|---|---|
| Ulises Estepa ([@HectorEstepa](https://github.com/HectorEstepa)) | Project Manager | Planificación, tablero (issues), riesgos, integración, informe |
| Maximiliano Rubio ([@Maxghos](https://github.com/Maxghos)) | Backend Developer | Endpoints, Saga, Circuit Breaker / Retry, pruebas funcionales |
| Sergio Rubio ([@Sergio-R5](https://github.com/Sergio-R5)) | Cloud Security Engineer | VPC, Security Groups, IAM mínimo privilegio, secretos (SSM), logs |
| Martín Vera [@MveraB014](https://github.com/MveraB014) | Database Engineer | Modelo de datos, transacciones, idempotencia, outbox, respaldos |

La planificación y las tareas de cada rol están en los [Issues](../../issues) y [Milestones](../../milestones).

Entregables PM: [plan, riesgos, correo, informe LaTeX/PDF y presentación](docs/pm/README.md).
Los [diagramas D2 de Terrastruct](docs/diagramas/README.md) incluyen fuentes y exportaciones.

## Arquitectura

```
Cliente ──► gateway :8080 ──► cuentas-service :8081 ───────► PostgreSQL (esquema cuentas)
                       └────► transferencias-service :8082 ─► PostgreSQL (esquema transferencias)
                                   │  REST + Circuit Breaker + Timeout + Retry
                                   └──► cuentas-service
                                   └──► outbox ──► Amazon SQS ──► cuentas-service (consumidor)
```

Diagramas completos (Mermaid), flujo de la Saga, estados, resiliencia y modelo de datos:
**[docs/ARQUITECTURA.md](docs/ARQUITECTURA.md)**

| Requisito de la pauta | Dónde está |
|---|---|
| Microservicios (≥ 2) | `cuentas-service`, `transferencias-service` (+ `gateway`) |
| Saga orquestada + compensación + verificación ante timeout ambiguo | `transferencias-service/.../saga/SagaOrquestador.java` |
| Circuit Breaker | `CuentasCliente.java` + `application.yml` (`resilience4j.circuitbreaker`) |
| Timeout + Retry acotado | `CuentasCliente.java` (timeouts) + `resilience4j.retry` |
| Idempotencia | Header `Idempotency-Key` + `UNIQUE (transferencia_id, tipo)` en movimientos |
| Mensajería SQS + duplicados | `OutboxPublicador.java` → SQS → `ConsumidorEventos.java` (`ON CONFLICT DO NOTHING`) |
| Transactional Outbox | `TransicionServicio.java` + tabla `outbox` |
| Persistencia separada | `db/init/01-esquemas.sh`: un esquema y un usuario por servicio |
| Entrada única | `gateway/` (Spring Cloud Gateway) |

## Ejecutar en local

**Interfaz web de demostración:** seguir [Demo web NubeBank](docs/DEMO_WEB.md). Con `.env` configurado:

```bash
docker compose -f docker-compose.yml -f docker-compose.demo.yml up -d --build
```

Abrir **http://localhost:8090/demo/**. Permite operar cuentas y transferencias reales del laboratorio y demostrar idempotencia, concurrencia y recuperación. La configuración para servirla en la EC2 existente está incluida; su validación nueva es local.

Requisitos: **Docker Desktop** (no se necesita Java ni Maven: se compila dentro de Docker).

```bash
cp .env.example .env        # y cambiar las contraseñas de ejemplo
docker compose up -d --build
./scripts/demo.sh           # ejecuta todos los escenarios y deja el log en evidencias/
```

Ver logs de seguimiento de una transferencia (todas las líneas llevan `[cid=...]`):
```bash
docker compose logs -f transferencias cuentas | grep -E "SAGA|OUTBOX|Evento|DUPLICADO"
```

Apagar: `docker compose down` (agregar `-v` para borrar los datos).

### Desarrollo sin Docker (opcional)
Con JDK 11 y Maven: `mvn verify` compila y ejecuta las pruebas unitarias (Saga y reglas de cuentas).

## API (a través del gateway, puerto 8080)

| Método | Ruta | Descripción |
|---|---|---|
| POST | `/cuentas` | Crear cuenta `{"titular":"Cuenta Demo A","saldoInicial":100000}` → 201 |
| GET | `/cuentas/{id}` | Datos de la cuenta |
| GET | `/cuentas/{id}/saldo` | Saldo actual |
| GET | `/cuentas/{id}/movimientos` | Débitos, créditos y reversos |
| PUT | `/cuentas/{id}/estado` | `{"estado":"BLOQUEADA"}` (para provocar una compensación) |
| POST | `/transferencias` | Header **`Idempotency-Key`** obligatorio. `{"cuentaOrigen":1,"cuentaDestino":2,"monto":30000}` |
| GET | `/transferencias/{id}` | Estado de la transferencia |
| GET | `/transferencias/{id}/historial` | Transiciones de la Saga |
| GET | `/transferencias?cuentaId=1` | Historial de transferencias de una cuenta |
| GET | `/notificaciones?transferenciaId=` | Eventos recibidos desde SQS |

**Respuestas de `POST /transferencias`:** `201` COMPLETADA · `200` COMPENSADA · `202` EN_REVISION · `422` RECHAZADA (fondos insuficientes, cuenta bloqueada) · `404` cuenta inexistente · `503` cuentas-service no disponible · `400` validación · `409` misma Idempotency-Key con otros datos. Un reintento con la misma key devuelve la misma transferencia con el header `Idempotent-Replayed: true`.

**Administración / demo** (requieren header `X-Admin-Token`):

| Método | Ruta | Uso |
|---|---|---|
| POST | `/admin/fallas` | `{"modo":"ERROR"}` (créditos responden 503), `{"modo":"LENTO","demoraMs":4000}` (timeout ambiguo), `{"modo":"NINGUNA"}` |
| GET | `/admin/circuit-breakers` | Estado de los circuitos (CLOSED / OPEN / HALF_OPEN) |
| POST | `/admin/circuit-breakers/{nombre}/reset` | Reiniciar un circuito para repetir la demo |
| GET | `/admin/outbox?transferenciaId=` | Eventos del outbox y si ya se publicaron |
| POST | `/admin/outbox/{eventId}/republicar` | Fuerza un mensaje duplicado en SQS |

Las rutas internas (`/cuentas/{id}/debitos|creditos|reversos`, `/movimientos`) **no** se pueden llamar desde fuera: el gateway responde 403.

## Evidencias que genera `scripts/demo.sh`

1. Saldos antes / después de una transferencia exitosa
2. Rechazo por fondos insuficientes (422) sin cambio de saldo
3. Duplicado idempotente (misma `Idempotency-Key` → misma transferencia, sin mover dinero) y conflicto 409
4. Falla definitiva del crédito (cuenta bloqueada) → **compensación**
5. Timeout ambiguo → **verificación** → completada sin compensar
6. Falla del servicio (503) → reintentos → compensación → **Circuit Breaker OPEN** → falla rápida → **recuperación** a CLOSED
7. Evento en SQS consumido + **duplicado ignorado**
8. Bloqueo de rutas internas y de `/admin` sin token
9. Logs de seguimiento con `X-Correlation-Id`

## Despliegue en AWS

Toda la infraestructura está como código en [`infra/aws/cloudbanking-infra.yaml`](infra/aws/cloudbanking-infra.yaml)
(CloudFormation). Desde **AWS CloudShell**:

```bash
git clone https://github.com/Sergio-R5/cloud-banking-lab.git && cd cloud-banking-lab
bash infra/aws/desplegar.sh          # secretos en SSM + stack + espera a que la API responda (~10 min)
export BASE_URL="https://<dominio-de-la-api>"
export ADMIN_TOKEN="$(aws ssm get-parameter --name /cloud-banking/admin-token \
  --with-decryption --query Parameter.Value --output text)"
bash scripts/demo.sh
bash infra/aws/eliminar.sh           # borra todo lo facturable al terminar
```

Crea: VPC propia con subred pública/privada, Security Group **solo HTTPS 443 (sin HTTP 80 ni SSH)**, TLS con certificado Let's Encrypt (Caddy), EC2 `t3.small` con IMDSv2 y
disco cifrado, rol IAM de **mínimo privilegio**, SQS + DLQ cifradas, bucket S3 privado de evidencias (solo TLS),
CloudWatch Logs con retención de 7 días. Los secretos viven en SSM Parameter Store (SecureString).
Detalle de los controles y cómo demostrarlos: **[docs/SEGURIDAD.md](docs/SEGURIDAD.md)**.

## Seguridad
- Sin secretos en el código ni en el repositorio (`.env` está en `.gitignore`; en AWS se usa SSM Parameter Store).
- Cada servicio usa un usuario de base de datos que solo tiene permisos sobre su propio esquema.
- Los contenedores no corren como root; solo el gateway expone un puerto.
