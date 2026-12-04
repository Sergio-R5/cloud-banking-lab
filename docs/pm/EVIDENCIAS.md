# Evidencias y criterios de entrega

La [validación del laboratorio](VALIDACION.md) reúne procedimientos y resultados locales. El [índice AWS](../evidencias-aws/README.md) conserva la evidencia publicada por Seguridad. Esta matriz resume qué está demostrado y qué requiere completar la entrega.

| Área | Evidencia disponible | Estado / acción siguiente | Responsable |
|---|---|---|---|
| API y microservicios | Demo local y AWS, respuestas HTTP e historial | Validado en ambos entornos | Dev |
| Saga y resiliencia | Éxito, rechazo, compensación, timeout y recuperación del circuito | Validado en los registros de demostración | Dev |
| Idempotencia y mensajería | Repetición de clave, conflicto 409, outbox y duplicado ignorado con SQS real | Validado; envío efectivo a la DLQ todavía no probado | Dev + DB + Security |
| Integridad y concurrencia | Cuadratura, saldo no negativo, duplicados paralelos y aislamiento | Validado localmente; [documentación de transacciones](../TRANSACCIONES.md) | DB |
| AWS y seguridad | EC2/VPC/SG, IAM 7/7, SSM, S3, CloudWatch y CloudTrail | Evidencias publicadas por Security | Security |
| Respaldo y restauración | No hay una restauración verificada en el paquete | Completar respaldo, restauración y consultas de control | DB |
| Capacidad | No hay medición de carga sostenida | Evaluar como ampliación operativa | Dev + Security + DB |
| Informe y presentación | LaTeX/PDF y PowerPoint/PDF integrados | Revisar la versión final por área | PM + todos |
| Correo y coordinación | Mensaje, planificación y plantilla de acta preparados | Registrar envío, reuniones y acuerdos reales | PM |
| Defensa | Guion y presentación preparados | Realizar dos ensayos cronometrados y grabar el respaldo | Todos |

## Control de ensayos

Las fechas son propuestas. Registrar los resultados después de cada ensayo.

| Ensayo | Fecha real | Duración exposición/demo | Preguntas por rol | Plan B probado | Log / video | Acciones |
|---|---|---|---|---|---|---|
| 1: 06-dic | Pendiente | Pendiente | Pendiente | Pendiente | Pendiente | Pendiente |
| 2: 09-dic | Pendiente | Pendiente | Pendiente | Pendiente | Pendiente | Pendiente |

Los registros de nuevas ejecuciones deben identificar revisión Git, ambiente, fecha y resultado. El [guion](GUION_DEMO.md) establece el procedimiento de la demostración y del Plan B.
