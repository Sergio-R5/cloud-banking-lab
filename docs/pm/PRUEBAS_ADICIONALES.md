# Pruebas locales adicionales

Ejecuté estas pruebas el **3 de diciembre de 2026**, después de la demo básica de 48 verificaciones. No se ejecutaron contra AWS. Se usó el mismo entorno local con Docker Desktop, PostgreSQL y ElasticMQ.

## Resultado

| Prueba | Ejecución y resultado medido |
|---|---|
| Fondos concurrentes | 3 rondas de 50 solicitudes, con 12 trabajadores por ronda. En cada ronda: 33 completadas y 17 rechazadas por fondos insuficientes. Saldos finales 10/990, total 1000 y ningún saldo negativo registrado |
| Misma clave en paralelo | 32 solicitudes con 16 trabajadores: una sola transferencia, un débito, un crédito y una notificación; saldos 900/100 |
| Clave con contenido distinto | 2 solicitudes simultáneas con la misma clave y montos 100/200: una aceptada y otra 409; un solo movimiento de cada tipo |
| Aislamiento de esquemas | Cada usuario consultó sus tablas y recibió `permission denied for schema` al consultar el esquema ajeno |
| Restricción de saldo | Intento SQL de saldo -1 rechazado por `ck_cuentas_saldo_no_negativo`. El saldo de la cuenta de prueba permaneció en 50 |
| Recuperación ante caída | Observé DEBITADA, detuve cuentas, recibí EN_REVISION y reinicié cuentas. El job terminó COMPLETADA, con saldos 900/100 y un movimiento por tipo |

**6 pruebas adicionales aprobadas, 0 fallas.** Son seis escenarios, no seis solicitudes HTTP. La prueba concurrente ejecutó 150 solicitudes en total. Se usaron cuentas ficticias nuevas y se conservaron los datos de la demo inicial.

También ejecuté `mvn verify` localmente dentro del contenedor Maven: **5 pruebas de CuentaServicio + 6 de SagaOrquestador, 0 fallas, 0 errores y BUILD SUCCESS**. Esta ejecución fue local, adicional a la CI previa.

## Reproducir

Requisitos: Python 3, Docker Compose, entorno ya levantado y `.env` con ADMIN_TOKEN. Desde la raíz:

```sh
python scripts/pruebas-integracion.py
```

El script usa solo la biblioteca estándar de Python, crea cuentas nuevas y guarda su JSON en `evidencias/`. La prueba de recuperación detiene brevemente el contenedor `cuentas` y lo reinicia. Ejecutar cuando nadie más use el entorno. El script no elimina cuentas ni volúmenes y no utiliza recursos AWS.

Para las pruebas unitarias se montó el repositorio en `/src` del contenedor `maven:3.9-eclipse-temurin-11` y se ejecutó `mvn -B verify`; Java y Maven no se instalaron en Windows.

## Evidencias

- [Resultados de integración en JSON](validacion/pruebas-adicionales-20261203.json).
- [Log de Maven local](validacion/mvn-verify-local-20261203.txt).
- [Log del job de recuperación](validacion/recuperacion-local-20261203.txt).
- [Script reproducible](../../scripts/pruebas-integracion.py).

La revisión de aplicación base fue `e618abb`; el JSON incluye el hash SHA-256 del script probado. Se comprobó que el log publicado no contiene los valores privados de `.env`. Los cinco contenedores quedaron activos después de las pruebas y el modo de fallas se restableció a NINGUNA.

## Límites

Estas pruebas aportan evidencia local de concurrencia, aislamiento y recuperación. No prueban alta disponibilidad, carga productiva, SQS real, despliegue AWS, respaldo/restauración ni los dos ensayos del equipo.
