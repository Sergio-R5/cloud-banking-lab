# Evidencias y criterios de entrega

La [validación del laboratorio](VALIDACION.md) reúne procedimientos y resultados locales. El [índice AWS](../evidencias-aws/README.md) conserva la evidencia publicada por Seguridad. Esta matriz resume qué está demostrado y qué requiere completar la entrega.

| Área | Evidencia disponible | Estado / acción siguiente | Responsable |
|---|---|---|---|
| API y microservicios | Demo local y AWS, respuestas HTTP e historial | Validado en ambos entornos | Dev |
| Saga y resiliencia | Éxito, rechazo, compensación, timeout y recuperación del circuito | Validado en los registros de demostración | Dev |
| Idempotencia y mensajería | Repetición de clave, conflicto 409, outbox y duplicado ignorado con SQS real | Validado; envío efectivo a la DLQ todavía no probado | Dev + DB + Security |
| Integridad y concurrencia | Cuadratura, saldo no negativo, duplicados paralelos y aislamiento | Validado localmente; [documentación de transacciones](../TRANSACCIONES.md) | DB |
| AWS y seguridad | EC2/VPC/SG, IAM 7/7, SSM, S3, CloudWatch, CloudTrail y **HTTPS 443** (demo 55/55) | Validado; puerto 80 cerrado | Security |
| Respaldo y restauración | `scripts/respaldo.sh` y `scripts/restaurar.sh`; restauración verificada en CI con miles de registros ([RESPALDOS.md](../RESPALDOS.md)) | Validado; respaldo diario a S3 con retención de 14 días | Security |
| Capacidad | 13.500 transferencias en AWS (14/14) y 4800 en cada CI; benchmark Java vs Python | Validado: unas 65 transferencias/s en t3.small; pruebas de horas pendientes | Dev + Security + DB |
| Informe y presentación | LaTeX/PDF y PowerPoint/PDF; decisiones Java/PostgreSQL y [presupuesto reproducible](../mejoras/costos/resultado.json) | Revisar la versión final por área | PM + todos |
| Correo y coordinación | Mensaje, planificación y plantilla de acta preparados | Registrar envío, reuniones y acuerdos reales | PM |
| Frontend | [Procedimiento](../DEMO_WEB.md) y [pruebas de navegador](validacion/frontend-local.json) | Validado en local contra API real; nueva publicación AWS pendiente | PM + Dev + Security |
| Defensa | 31 diapositivas principales y 6 de anexo; [guion](presentacion/GUION_POR_ROL.md) con tiempo para demo | Dos ensayos, tres checkpoints reales y video de respaldo por registrar | Todos |

## Participación de cada integrante

Contribuciones registradas en GitHub (issues asignados y pull requests integrados en `main`).

| Integrante | Rol | Issues cerrados | Aportes principales |
|---|---|---|---|
| Ulises Estepa | Project Manager | #3, #5, #6 | Plan del proyecto, registro de riesgos, informe técnico consolidado, presentación, validación local y correo del avance (PR #26 y #30) |
| Maximiliano Rubio | Backend | #8, #9, #10, #11 | Saga documentada y manejo de errores HTTP, colección Postman, evidencias de circuit breaker, timeout y retry (PR #23, #24 y #25) |
| Martín Vera | Base de datos | #18, #19, #20 | Modelo de datos y aislamiento, pruebas de concurrencia y cuadratura, idempotencia y outbox (PR #27, #28 y #29) |
| Sergio Rubio | Cloud Security | #12 a #17, #31 a #34 | Infraestructura CloudFormation, red, IAM, secretos, SQS, logs y costos; HTTPS 443; respaldos (#21); correcciones del profesor: carga, benchmark, gateway y demo de concurrencia |

## Seguimiento de milestones

| Hito | Fecha | Estado |
|---|---|---|
| Avance preliminar | 04-12-2026 | Entregado ([entrega_04_dic](entrega_04_dic/)) |
| Correcciones del profesor (hito 2) | 09-12-2026 | Completadas: issues #31 a #34, HTTPS 443 y respaldos |
| Presentación final | 11-12-2026 | Material listo; faltan los dos ensayos del equipo |

## Control de ensayos

Las fechas son propuestas. Registrar los resultados después de cada ensayo.

| Ensayo | Fecha real | Duración exposición/demo | Preguntas por rol | Plan B probado | Log / video | Acciones |
|---|---|---|---|---|---|---|
| 1: 06-dic | Pendiente | Pendiente | Pendiente | Pendiente | Pendiente | Pendiente |
| 2: 09-dic | Pendiente | Pendiente | Pendiente | Pendiente | Pendiente | Pendiente |

Los registros de nuevas ejecuciones deben identificar revisión Git, ambiente, fecha y resultado. El [guion](GUION_DEMO.md) establece el procedimiento de la demostración y del Plan B.
