# Matriz de evidencias y aceptación

Corte documental: 03-12-2026, base `d2ec67dcc36668d7d7e5342c8194cb3899e87ece`. Actualización: la aplicación se ejecutó localmente y pasó 48 verificaciones; ver [VALIDACION_LOCAL.md](VALIDACION_LOCAL.md). También pasaron seis pruebas adicionales de integración y once unitarias locales; ver [PRUEBAS_ADICIONALES.md](PRUEBAS_ADICIONALES.md). Validación en AWS (Cloud Security): la misma demo pasó 48/48 contra la EC2 con Amazon SQS real (28-11 y 03-12) y la prueba de permisos IAM dio 7/7; ver [../evidencias-aws/](../evidencias-aws/README.md).

**Código** = implementado/configurado en archivos. **Reportado** = resultado publicado por el equipo. **Pendiente** = falta adjuntar o repetir evidencia verificable. Un estado cerrado de GitHub no sustituye un resultado de ejecución.

| ID | Requisito / puntos de rúbrica | Fuente de implementación | Evidencia disponible / estado | Evidencia para entrega y responsable |
|---|---|---|---|---|
| E01 | API y microservicios / 20 | README, controllers, Compose | Código | Demo local acreditada en VALIDACION_LOCAL.md; Backend valida cierre final |
| E02 | Saga / 20 | SAGA.md y SagaOrquestador | Reportado: pruebas unitarias; código | Éxito, rechazo, compensación e historial comprobados en log local; Backend |
| E03 | Resiliencia e idempotencia / 15 | RESILIENCIA.md, application.yml | Capturas de CB/reintentos en docs/evidencias; validación visual de fuentes al integrar | Log local completo: misma key, 409, crédito lento, OPEN y recuperación; Backend |
| E04 | Mensajería/persistencia / 15 | Outbox, consumidor, migraciones | Código | Aislamiento y cuadratura concurrente acreditados en pruebas adicionales; falta SQS real; Backend + Database |
| E05 | AWS y seguridad / 10 | CloudFormation, SEGURIDAD.md | Código; issues #12–#15/#17 cerrados al corte | EC2/VPC/SG, permitido/denegado IAM, SSM sin valor secreto, S3 privado, CloudWatch; Security |
| E06 | Informe y diagramas / 10 | docs/informe y docs/diagramas | Paquete PM | Validar secciones por rol y sustituir pendientes por evidencias reales; PM |
| E07 | Defensa / 10 | Guion y presentación | Preparado | Dos ensayos reales y una pregunta respondida por integrante; todos |
| E08 | Respaldos | Issue #21 | Pendiente | Log de backup, restauración y consultas de control; Database |

## Evidencias mínimas a capturar

| Escenario de demo.sh | Resultado esperado (NO resultado nuevo medido) | Archivo sugerido |
|---|---|---|
| Pasos 1–4 | A=100000 y B=5000; tras 30000: A=70000, B=35000 | 01-saldos-antes-despues.png |
| Paso 5 | 422, FONDOS_INSUFICIENTES, B permanece 35000 | 02-rechazo.png |
| Paso 6 | Mismo UUID, Idempotent-Replayed=true; otro payload=409 | 03-idempotencia.png |
| Paso 7 | COMPENSADA, débito + reverso, A=70000 y C=0 | 04-compensacion.png |
| Paso 8 | COMPLETADA, CONFIRMADA_TRAS_VERIFICAR, A=68000/B=37000 | 05-timeout.png |
| Paso 9 | CB OPEN, HALF_OPEN, CLOSED; A=67000/B=38000 al final | 06-circuit-breaker.png |
| Paso 10 | Evento publicado y una sola notificación tras republicar | 07-sqs-duplicado.png |
| Pasos 11–12 | 403 ruta interna, 401 admin sin token, historial | 08-seguridad-historial.png |
| Logs | cid correlacionado entre servicios y transferencia | 09-correlacion.log |

Conservar log completo `evidencias/demo-*.log`, código de salida, fecha/hora, SHA, ambiente local/AWS y ejecutor. Para repetir demo.sh usar una ejecución completa: crea cuentas nuevas y cambia el estado de fallas/circuitos. No correrlo contra datos que se deban preservar ni simultáneamente con otro ensayo.

Subir copias revisadas a S3 con el procedimiento del responsable Security y guardar URI privada en el índice. Revisar que no aparezcan tokens, contraseñas, `.env` ni datos personales. No fabricar capturas ni usar saldos esperados como resultados medidos.

## Control de ensayos (sin ejecuciones registradas)

| Ensayo propuesto | Fecha real | Duración exposición/demo | Preguntas por rol | Plan B probado | Log / video | Incidencias y responsable |
|---|---|---|---|---|---|---|
| 1: 06-dic | Pendiente | Pendiente | Pendiente | Pendiente | Pendiente | Pendiente |
| 2: 09-dic | Pendiente | Pendiente | Pendiente | Pendiente | Pendiente | Pendiente |
