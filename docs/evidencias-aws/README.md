# Evidencias de validación en AWS

Validación **operativa** de la solución desplegada en AWS (stack CloudFormation `cloud-banking`, región `us-east-1`).
Responsable: Cloud Security Engineer. Los identificadores sensibles (ID de cuenta, nombre público de la EC2,
nombre del bucket) están **enmascarados**; las versiones completas quedan en el bucket S3 privado de evidencias.

| Evidencia | Archivo | Fecha | Resultado |
|---|---|---|---|
| Demo end-to-end contra la EC2 (Amazon SQS real, CloudWatch, SSM) | [demo-aws-20261203.txt](demo-aws-20261203.txt) | 03-12-2026 | **48 verificaciones OK, 0 fallos** (también 48/48 el 28-11) |
| Mínimo privilegio del rol IAM (permitido / denegado) | [permisos-iam-20261128.txt](permisos-iam-20261128.txt) | 28-11-2026 | **7/7**: 2 permitidas, 5 denegadas |
| Infraestructura desplegada: stack, EC2 (IMDSv2, sin llave SSH, disco cifrado), SG (solo 80; reemplazado por 443 el 09-12-2026), política IAM, SQS (SSE + DLQ), SSM SecureString, S3 (bloqueo público + cifrado), CloudWatch Logs, Budget | [infra-aws-20261203.txt](infra-aws-20261203.txt) | 03-12-2026 | 18 recursos `CREATE_COMPLETE` |
| Auditoría CloudTrail de las acciones de administración | [cloudtrail-eventos-20261203.txt](cloudtrail-eventos-20261203.txt) | 03-12-2026 | 12 eventos del proyecto |
| **Solo HTTPS 443**: SG con única regla TCP 443, TLS 1.3 con certificado Let's Encrypt, HSTS, TLS 1.1 rechazado, puerto 80 cerrado y demo completa por HTTPS | [https-443-20261209.txt](https-443-20261209.txt) | 09-12-2026 | **55 OK, 0 fallas** |
| Respaldo diario a S3 (timer systemd 03:00 UTC, retención 14 días) y restauración verificada en la EC2: 0 fallas | [respaldo-aws-20261211.txt](respaldo-aws-20261211.txt) | 11-12-2026 | `RESTAURACION VERIFICADA` |
| Prueba de carga por HTTPS 443: 6500 transferencias, cuenta caliente 1000/1000, idempotencia y dinero conservado | [carga-https-20261211.txt](carga-https-20261211.txt) | 11-12-2026 | 14 OK, 0 fallidas |

## Qué demuestran (para el informe)
- La **misma demo** que se valida en local y en CI pasa **contra AWS**, con **Amazon SQS real** (outbox → SQS → consumidor, duplicado ignorado).
- El **Circuit Breaker** se abre (`OPEN`, 100 % fallas, 1 llamada rechazada) y se recupera (`HALF_OPEN` → `CLOSED`) en AWS.
- El **rol IAM** solo puede usar su cola, sus secretos, su grupo de logs y su bucket; todo lo demás es **AccessDenied**.
- La red expone **solo el puerto 443 (HTTPS, TLS 1.2/1.3, certificado Let's Encrypt)** desde el 09-12-2026; antes era el 80, cerrado tras la revisión del hito 2; la EC2 **no tiene llave SSH** y se administra por **Session Manager** (eventos `SendCommand` en CloudTrail).
- Los **secretos** existen solo como `SecureString` en SSM; ningún valor aparece en logs ni en el repositorio.
- Los **logs** de los 4 contenedores llegan a CloudWatch (`/cloud-banking/app`, retención 7 días) con `cid` para seguir cada transferencia.

## Cómo se generan
```bash
# En AWS CloudShell, desde la raíz del repositorio:
export BASE_URL="https://<dominio-de-la-api>"
export ADMIN_TOKEN="$(aws ssm get-parameter --name /cloud-banking/admin-token \
  --with-decryption --query Parameter.Value --output text)"
bash scripts/demo.sh > ~/demo-aws.log 2>&1
# En la EC2 (Session Manager): sudo bash /opt/cloud-banking-lab/infra/aws/probar-permisos.sh > permisos.log
DEMO_LOG=~/demo-aws.log PERMISOS_LOG=~/permisos.log bash infra/aws/recolectar-evidencias.sh
```

## Fuera de lo validado
- Recuperación completa ante pérdida de la instancia con RTO medido. La restauración de PostgreSQL sí está verificada en el registro del 11-12-2026.
- Alta disponibilidad: hay una sola EC2 en una zona (decisión de costo documentada).
