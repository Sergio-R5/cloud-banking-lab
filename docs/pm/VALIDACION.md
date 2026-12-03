# Validación del laboratorio

Los registros distinguen las pruebas locales con PostgreSQL y ElasticMQ de la validación AWS publicada por el área de Seguridad. Todos los montos y titulares son ficticios.

| Evaluación | Ambiente | Resultado | Registro |
|---|---|---|---|
| Demostración funcional | Docker / ElasticMQ | 48 verificaciones aprobadas, salida 0 | [Log completo](validacion/demo-local-20261203.txt) y [resumen](validacion/resultado-local.json) |
| Pruebas unitarias | Contenedor Maven | 11 aprobadas, sin fallas ni errores | [Log de Maven](validacion/mvn-verify-local-20261203.txt) |
| Escenarios adicionales | Docker / PostgreSQL | 6 aprobados | [Resultados JSON](validacion/pruebas-adicionales-20261203.json) |
| Demostración con SQS real | EC2 / AWS | 48 verificaciones aprobadas | [Registro AWS](../evidencias-aws/demo-aws-20261203.txt) |
| Permisos del rol de instancia | EC2 / IAM | 7/7 resultados esperados | [Registro IAM](../evidencias-aws/permisos-iam-20261128.txt) |

## Validación funcional

La ejecución local utilizó gateway, Cuentas, Transferencias, PostgreSQL y ElasticMQ. La base de datos se encontró saludable y el gateway publicó el puerto 8080. Docker compiló la aplicación dentro de los contenedores.

Desde la raíz del proyecto, con Docker Desktop activo y `.env` configurado:

```sh
docker compose up -d --build
bash scripts/demo.sh
```

La demostración comprobó creación de cuentas, saldos, transferencias exitosas, rechazo por fondos insuficientes, idempotencia y conflicto de clave, compensación, timeout ambiguo, recuperación del circuito, consumo y deduplicación de eventos, historial y controles del gateway.

El script terminó en 51,98 s, excluyendo descarga, compilación y arranque. Las cuentas de esa ejecución finalizaron con saldos 67000, 38000 y 0: se conservó el total inicial de 105000. La revisión y el entorno registrados se mantienen en el resumen JSON.

La aplicación es una API disponible en `http://localhost:8080`; no tiene interfaz web en la raíz. Para detener el entorno conservando los datos:

```sh
docker compose down
```

## Escenarios adicionales

| Escenario | Resultado observado |
|---|---|
| Concurrencia | 3 rondas de 50 solicitudes, con 12 trabajadores por ronda. En cada una: 33 completadas, 17 rechazadas por fondos insuficientes y saldos finales 10/990; total 1000, sin saldos negativos |
| Misma clave en paralelo | 32 solicitudes con 16 trabajadores: una transferencia, un débito, un crédito y una notificación; saldos 900/100 |
| Clave con datos distintos | Dos solicitudes con montos 100/200: una aceptada y otra con HTTP 409; sin movimientos duplicados |
| Aislamiento de esquemas | Acceso a tablas propias permitido; acceso al esquema ajeno denegado |
| Saldo no negativo | SQL con saldo -1 rechazado por la restricción; la cuenta de prueba conservó 50 |
| Recuperación del servicio | DEBITADA → EN_REVISION durante la interrupción de Cuentas → COMPLETADA después del reinicio; saldos 900/100, sin duplicados |

Las seis filas representan escenarios, no el número de solicitudes HTTP. El [script reproducible](../../scripts/pruebas-integracion.py) usa la biblioteca estándar de Python y genera su JSON en `evidencias/`:

```sh
python scripts/pruebas-integracion.py
```

Requiere el entorno levantado y `.env` con el token administrativo. Crea cuentas nuevas y detiene brevemente el contenedor `cuentas` para evaluar la recuperación; coordinar su ejecución con quienes estén usando el entorno. Al terminar las pruebas registradas, el servicio quedó restablecido y el modo de fallas volvió a NINGUNA. El [log de reconciliación](validacion/recuperacion-local-20261203.txt) conserva el resultado observado.

## Pruebas unitarias

Se ejecutó `mvn -B verify` en un contenedor `maven:3.9-eclipse-temurin-11`, con el repositorio montado en `/src`. Aprobaron cinco pruebas de `CuentaServicio` y seis de `SagaOrquestador`, con `BUILD SUCCESS`. La compilación de las imágenes de aplicación omite las pruebas; esta ejecución unitaria fue independiente de ese build.

## Validación AWS y límites

Seguridad publicó la misma demostración con Amazon SQS real, la prueba IAM y la comprobación de infraestructura y auditoría. El [índice de evidencias AWS](../evidencias-aws/README.md) es la referencia para esos registros; se conservan separados de los locales.

Quedan fuera de lo demostrado: restauración desde respaldos, envío forzado de un mensaje hasta la DLQ y capacidad bajo carga sostenida. Reiniciar Cuentas conservando la base existente no equivale a restaurar PostgreSQL. Los ensayos de exposición y la ejecución individual de cada integrante se registran por separado en el seguimiento del proyecto.
