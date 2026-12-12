# Respaldos y restauración de la base

La base `banking` vive en el volumen de la EC2. Si se elimina o reemplaza la instancia, el volumen se pierde. Por eso la base se respalda fuera de la instancia y cada respaldo se puede restaurar y verificar.

| Aspecto | Decisión |
|---|---|
| Método | `pg_dump -Fc` de los esquemas `cuentas` y `transferencias` en una sola instantánea, consistente entre esquemas. Cada esquema se puede restaurar por separado con `pg_restore -n`. |
| Integridad | `manifiesto.txt`: SHA-256 del archivo y métricas de control (cuentas, suma de saldos, saldos negativos, movimientos, transferencias, outbox). |
| Frecuencia | Diaria a las 03:00 UTC (timer systemd `cloud-banking-respaldo.timer`, instalado por `infra/aws/arranque-ec2.sh`). A mano antes de eliminar el stack. |
| Ubicación | Bucket S3 privado del proyecto, prefijo `respaldos/<fecha>/`, cifrado AES256, acceso público bloqueado, solo TLS. El nombre del bucket está en el parámetro SSM `/cloud-banking/bucket-evidencias`. |
| Retención | 14 días en S3 (regla de ciclo de vida) y los 7 más recientes en la instancia (`respaldos/`, ignorado por git). |
| RPO / RTO | RPO objetivo de 24 h, condicionado a respaldos diarios exitosos y supervisados. `pg_restore` tardó menos de 1 s en la prueba, pero el RTO completo (infraestructura, secretos, API, TLS/DNS y validación) aún no se midió; no se garantiza recuperación en 5 min. |

## Estado en AWS

Activo desde el 11-12-2026 ([evidencia](evidencias-aws/respaldo-aws-20261211.txt)): primer respaldo subido a S3 cifrado, restauración verificada con 0 fallas y timer programado a las 03:00 UTC.

En el stack actual, la regla de retención y el timer se aplicaron directamente (CLI y Systems Manager), no con una actualización de CloudFormation. Actualizar el stack habría reemplazado la EC2, porque la plantilla resuelve la AMI más reciente de Amazon Linux y había una nueva, y eso habría cambiado la IP y la URL de la API. Un despliegue nuevo crea todo desde la plantilla.

## Uso

Local:

```bash
bash scripts/respaldo.sh                      # crea respaldos/<fecha>/banking.dump + manifiesto.txt
bash scripts/restaurar.sh respaldos/<fecha>   # restaura en banking_restaurada y verifica
```

En la EC2 (Session Manager):

```bash
cd /opt/cloud-banking-lab
sudo systemctl start cloud-banking-respaldo.service      # respaldo inmediato a S3
sudo journalctl -u cloud-banking-respaldo.service -n 20  # resultado
COMPOSE="docker compose -f docker-compose.yml -f docker-compose.aws.yml" \
  sudo -E bash scripts/restaurar.sh respaldos/<fecha>    # prueba de restauración
```

## Qué verifica la restauración

`scripts/restaurar.sh` restaura en una base aparte (`banking_restaurada`), sin tocar la base en uso, y comprueba:

1. El SHA-256 del archivo coincide con el del manifiesto.
2. Las métricas restauradas son iguales a las del manifiesto.
3. No hay saldos negativos.
4. Todos los movimientos pertenecen a una cuenta existente.
5. No hay movimientos duplicados por transferencia y tipo.
6. Cada transferencia completada conserva su historial de Saga.

La CI ejecuta respaldo y restauración después de la prueba de carga de miles de transferencias (paso "Respaldo y restauracion verificada"). El manifiesto y el log quedan en el artefacto `evidencias-demo`.

Resultado de referencia (CI, 10-12-2026):

```
manifiesto: cuentas=211 saldo_total=2261000.00 saldos_negativos=0 movimientos=7320 transferencias=4212 outbox=4212
restaurada: cuentas=211 saldo_total=2261000.00 saldos_negativos=0 movimientos=7320 transferencias=4212 outbox=4212
RESULTADO: 0 fallas — RESTAURACION VERIFICADA
```

## Restauración real ante desastre

Con un stack nuevo y la base vacía:

```bash
aws s3 cp s3://<bucket>/respaldos/<fecha>/ respaldos/<fecha>/ --recursive
docker compose -f docker-compose.yml -f docker-compose.aws.yml stop cuentas transferencias
docker compose -f docker-compose.yml -f docker-compose.aws.yml exec -T postgres \
  sh -c 'pg_restore -U "$POSTGRES_USER" -d banking --clean --if-exists' < respaldos/<fecha>/banking.dump
docker compose -f docker-compose.yml -f docker-compose.aws.yml start cuentas transferencias
```

`--clean` reemplaza los objetos de ambos esquemas; los usuarios `cuentas_app` y `transferencias_app` ya existen porque los crea `db/init`. Flyway reconoce las migraciones restauradas en su tabla de historial y no las vuelve a aplicar.

En producción se usaría Amazon RDS con respaldos automáticos y recuperación a un punto en el tiempo.
