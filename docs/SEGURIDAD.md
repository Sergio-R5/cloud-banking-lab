# Controles de seguridad en AWS — Cloud Banking Lab

Responsable: **Cloud Security Engineer** (Sergio Rubio). Infraestructura como código:
[`infra/aws/cloudbanking-infra.yaml`](../infra/aws/cloudbanking-infra.yaml).

## 1. Diseño de red (issue #12)

```mermaid
flowchart TB
    Internet((Internet)) -->|HTTPS 443 · TLS 1.2/1.3| IGW[Internet Gateway]
    subgraph VPC["VPC cloud-banking-vpc 10.20.0.0/16"]
        subgraph PUB["Subred pública 10.20.1.0/24"]
            EC2["EC2 t3.small (AL2023)<br/>SG: entrada solo 443/tcp<br/>Docker: Caddy :443 (TLS) → gateway → cuentas, transferencias, PostgreSQL (red interna)"]
        end
        subgraph PRIV["Subred privada 10.20.2.0/24 (reservada para RDS)"]
            RDS[(sin uso: la BD corre en la EC2<br/>para controlar costos)]
        end
    end
    IGW --> EC2
    EC2 -->|HTTPS 443| SQS[[Amazon SQS]]
    EC2 -->|HTTPS 443| SSM[SSM Parameter Store / Session Manager]
    EC2 -->|HTTPS 443| CW[CloudWatch Logs]
    EC2 -->|HTTPS 443| S3[(S3 evidencias)]
```

| Control | Implementación |
|---|---|
| Aislamiento | VPC propia `10.20.0.0/16` (no se usa la VPC por defecto) |
| Exposición mínima | Security Group con **una sola regla de entrada: TCP 443 (HTTPS)**. El puerto 80 está cerrado. `CidrPermitido` permite restringirlo a la IP del equipo |
| Cifrado en tránsito | **HTTPS obligatorio**: Caddy termina **TLS 1.2/1.3** con un certificado **válido de Let's Encrypt** para `<ip-publica>.sslip.io`, obtenido con el reto **TLS-ALPN-01** por el mismo puerto 443 (no requiere abrir el 80) y renovado automáticamente. Envía **HSTS**. El gateway ya no publica puerto: solo Caddy lo alcanza por la red interna |
| Sin SSH | **No hay puerto 22.** La administración es por **AWS Systems Manager Session Manager** (auditado en CloudTrail, sin llaves `.pem`) |
| Servicios internos | `cuentas-service`, `transferencias-service` y PostgreSQL **no publican puertos**: solo se alcanzan por la red interna de Docker. El gateway además bloquea las rutas internas (`/cuentas/{id}/debitos|creditos|reversos`, `/movimientos`) con 403 |
| Salida restringida | Egress solo 443 (APIs de AWS, GitHub, Docker Hub) y 80 (repositorios de paquetes) |
| Subred privada | Reservada para un RDS futuro (sin ruta a Internet). Se usa PostgreSQL autoadministrado para controlar costos (permitido por la pauta) |

## 2. IAM de mínimo privilegio (issue #13)

Rol `cloud-banking-ec2-rol` (perfil de instancia), única identidad que usan los contenedores, mediante credenciales **temporales** obtenidas por IMDSv2:

| Sid | Acciones | Recurso (acotado) |
|---|---|---|
| UsarSoloLaColaDelProyecto | `sqs:SendMessage, ReceiveMessage, DeleteMessage, ChangeMessageVisibility, GetQueueUrl, GetQueueAttributes` | ARN de `transferencias-eventos` |
| LeerSoloSecretosDelProyecto | `ssm:GetParameter(s)` | `arn:aws:ssm:<región>:<cuenta>:parameter/cloud-banking/*` |
| EscribirLogsDelProyecto | `logs:CreateLogStream, PutLogEvents, DescribeLogStreams` | grupo `/cloud-banking/app` |
| GuardarEvidencias / ListarBucketEvidencias | `s3:PutObject, GetObject` / `s3:ListBucket` | solo el bucket de evidencias |
| (administrada) | `AmazonSSMManagedInstanceCore` | Session Manager |

- **Sin comodines de recurso** en permisos de escritura, sin permisos de IAM, EC2 ni de otras colas/buckets.
- La desencriptación de los SecureString usa la llave administrada `aws/ssm`, cuya política solo permite usarla **a través de SSM**; por eso no se otorga `kms:Decrypt` explícito.
- `IMDSv2` obligatorio (`HttpTokens: required`) mitiga el robo de credenciales por SSRF; `HopLimit 2` permite que los contenedores lleguen a IMDS.

**Demostración permitido/denegado** — dentro de la EC2 (Session Manager):
```bash
sudo bash /opt/cloud-banking-lab/infra/aws/probar-permisos.sh
```
Resultado esperado: SQS del proyecto y secreto del proyecto **PERMITIDO**; listar todas las colas, leer otro parámetro, listar buckets, describir EC2 y crear usuarios IAM **DENEGADO**.

## 3. Secretos (issue #14)

| Secreto | Dónde vive | Quién lo lee |
|---|---|---|
| `/cloud-banking/db/admin-password` | SSM Parameter Store (SecureString, KMS) | arranque de la EC2 → contenedor postgres |
| `/cloud-banking/db/cuentas-password` | ídem | cuentas-service (usuario `cuentas_app`) |
| `/cloud-banking/db/transferencias-password` | ídem | transferencias-service (usuario `transferencias_app`) |
| `/cloud-banking/admin-token` | ídem | gateway (protege `/admin/**`) |

- Se generan **al azar** con `infra/aws/crear-secretos.sh` (nunca se imprimen ni se versionan).
- `infra/aws/arranque-ec2.sh` los lee con el rol IAM y escribe `/opt/cloud-banking-lab/.env` con permisos **600**.
- En el repositorio solo existe `.env.example` con valores de ejemplo; `.env` está en `.gitignore`.
- Para SQS **no hay credenciales**: el SDK usa el rol de la instancia (`DefaultCredentialsProvider`).
- Cada microservicio usa un **usuario de base de datos distinto** que solo tiene permisos sobre su esquema.

## 4. Mensajería (issue #15)

- Cola `transferencias-eventos` con **cifrado SSE-SQS**, visibilidad 30 s, retención 4 días.
- **DLQ** `transferencias-eventos-dlq`: tras 5 recepciones fallidas el mensaje se aparta para análisis (no se pierde ni bloquea la cola).
- Entrega **al menos una vez**: el consumidor deduplica por `eventId` (`UNIQUE` en `notificaciones`).

## 5. Registros y evidencias (issue #16)

| Fuente | Destino |
|---|---|
| Logs de los 4 contenedores (con `[cid=...]` para seguir cada transferencia) | CloudWatch Logs `/cloud-banking/app`, un *stream* por servicio, retención 7 días |
| Acciones de administración (creación del stack, Session Manager, cambios IAM) | CloudTrail – historial de eventos (90 días, sin costo) |
| Log de `scripts/demo.sh`, capturas, informe | S3 privado (bloqueo de acceso público, cifrado AES-256, solo TLS) |

Buscar una transferencia en CloudWatch Logs Insights:
```
fields @timestamp, @logStream, @message
| filter @message like /SAGA|OUTBOX|DUPLICADO/
| sort @timestamp desc
```

## 6. Costos (issue #17)

| Recurso | Costo aproximado | Medida |
|---|---|---|
| EC2 t3.small | ~USD 0,021/h (~0,50/día) | Detener o eliminar cuando no se usa (`eliminar.sh`) |
| IPv4 pública | USD 0,005/h | Se libera al eliminar la instancia |
| EBS gp3 20 GB | ~USD 1,6/mes | Se borra con la instancia (`DeleteOnTermination`) |
| SQS, CloudWatch Logs, S3, SSM estándar | centavos o capa gratuita | Retención de logs de 7 días |
| **Sin** NAT Gateway, ALB ni RDS | — | Evitados a propósito (son los recursos más caros) |

Todo se elimina con `bash infra/aws/eliminar.sh`. Recomendado: un AWS Budget con alerta de USD 5.

## 7. Evidencias de validación en AWS

Resultados reales sobre la infraestructura desplegada (demo 48/48 con SQS real, IAM 7/7, CloudTrail, CloudWatch, S3, Budget): **[docs/evidencias-aws/](evidencias-aws/README.md)**.
