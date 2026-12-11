# Guion de la presentación por rol

10 minutos de exposición y 5 de preguntas. Cada integrante expone un bloque seguido. Su nombre y rol aparecen arriba a la derecha de cada diapositiva, y las notas del expositor indican quién habla y cuánto tiempo.

| Bloque | Expone | Diapositivas | Tiempo | Acumulado |
|---|---|---|---|---|
| Problema, propuesta y objetivos | Ulises Estepa · Project Manager | 1–5 | 1:30 | 1:30 |
| Tecnología, arquitectura, Saga y resiliencia | Maximiliano Rubio · Backend | 6–14 | 3:00 | 4:30 |
| Datos, validación, integridad y respaldos | Martín Vera · Base de datos | 15–20 | 2:30 | 7:00 |
| AWS, permisos, HTTPS, carga y costos | Sergio Rubio · Cloud Security | 21–25 | 2:00 | 9:00 |
| Limitaciones y conclusiones | Ulises Estepa · Project Manager | 26–27 | 1:00 | 10:00 |

Regla para ceder la palabra: cada uno termina nombrando al siguiente y su tema, por ejemplo: "Ahora Maximiliano explica cómo está construido".

## Ulises Estepa · Project Manager (1:30)

| # | Diapositiva | Qué decir |
|---|---|---|
| 1 | Portada | Somos el equipo Alan Turing. Presentamos Cloud Banking Lab, un laboratorio de transferencias ficticias con microservicios en AWS. |
| 2 | Quién expone cada parte | Presentar a cada integrante y su rol. "Cada uno explica la parte que construyó." |
| 3 | Qué es Cloud Banking Lab | Laboratorio académico, fondos ficticios. Permite ver cómo colaboran varios servicios y qué pasa cuando uno falla. |
| 4 | Problema y propuesta de valor | Una falla en medio de una transferencia deja el resultado incierto; repetirla puede duplicar el dinero. Nuestra API muestra cómo se completa, compensa o recupera. |
| 5 | Objetivos | Gestionar cuentas y transferencias, responder ante fallas y evaluar la solución en Docker y AWS. Ceder a Maximiliano. |

## Maximiliano Rubio · Backend (3:00)

| # | Diapositiva | Qué decir |
|---|---|---|
| 6 | Por qué Java con Spring Boot | Spring Boot ordena la API y las validaciones; transacciones con PostgreSQL; Docker hace la ejecución reproducible. |
| 7 | Java frente a Python | No lo supusimos, lo medimos: rendimiento empatado porque el límite es PostgreSQL. Python usa menos memoria; elegimos Java por la pauta, Resilience4j y Spring Cloud Gateway. |
| 8 | Componentes | El gateway recibe todo; Transferencias coordina; Cuentas maneja saldos; PostgreSQL con dos esquemas; SQS lleva las notificaciones. |
| 9 | Por qué un API Gateway | Una sola entrada; las rutas internas de débito y crédito responden 403, así que solo la Saga mueve dinero. Cuesta 9,8 ms y 0 USD. |
| 10 | Flujo de una transferencia | Recibir y validar, descontar y abonar, confirmar y notificar. Ejemplo: A 1000 → 900, B 0 → 100. |
| 11 | API | Las rutas principales. Toda transferencia exige Idempotency-Key: repetirla no repite el movimiento. |
| 12 | Saga | Tres finales: COMPLETADA, COMPENSADA (se devuelve el dinero) o EN_REVISION si no se puede verificar. Antes de compensar, consulta los movimientos. |
| 13 | Resiliencia | Timeout de 2 s, tres intentos con pausas, y circuit breaker que se abre 15 s ante fallas repetidas. |
| 14 | Notificaciones | Estado y evento se guardan en la misma transacción (outbox); se publican a SQS y se consumen una sola vez por event_id. Ceder a Martín. |

## Martín Vera · Base de datos (2:30)

| # | Diapositiva | Qué decir |
|---|---|---|
| 15 | Modelo de datos | Cada servicio tiene su esquema y su usuario. Bloqueos de cuenta y restricciones SQL impiden saldos negativos y movimientos repetidos. |
| 16 | Cómo se validó | Pruebas unitarias, demo integrada (también en AWS con SQS real) y escenarios adicionales de concurrencia y recuperación. |
| 17 | Resultados funcionales | 48 verificaciones aprobadas; el total 105000 se conserva. |
| 18 | Concurrencia y duplicados | Con solicitudes simultáneas nunca se gastó más de lo que había; 32 repeticiones con la misma clave dieron una sola transferencia. |
| 19 | Recuperación | Se apagó Cuentas a mitad de una transferencia: quedó EN_REVISION y al volver se completó sola, con saldos correctos. |
| 20 | Respaldos | Respaldo diario a S3 con retención de 14 días; la restauración se prueba automáticamente con miles de registros y 0 fallas. Ceder a Sergio. |

## Sergio Rubio · Cloud Security (2:00)

| # | Diapositiva | Qué decir |
|---|---|---|
| 21 | Infraestructura AWS | Todo definido en CloudFormation: EC2 con Docker, VPC, SQS con DLQ, CloudWatch y S3 privado. |
| 22 | Permisos IAM | El rol de la instancia solo hace lo necesario: 2 operaciones permitidas y 5 denegadas, probado desde la EC2. |
| 23 | HTTPS 443 | Corrección pedida por el profesor: el puerto 80 está cerrado; solo entra HTTPS con TLS 1.3 y certificado válido. Demo 55/55 por HTTPS, sin costo extra. |
| 24 | Carga en AWS | 13.500 transferencias, 2000 simultáneas sobre una cuenta: exactamente 1000 aceptadas. El dinero total no cambió. Capacidad: unas 65 transferencias por segundo. |
| 25 | Costos | La EC2 actual cuesta unos 21 USD al mes; alta disponibilidad costaría 74 a 85. Para el laboratorio la opción actual es la adecuada. Ceder a Ulises. |

## Ulises Estepa · Project Manager (1:00)

| # | Diapositiva | Qué decir |
|---|---|---|
| 26 | Limitaciones | Fondos ficticios y sin autenticación de clientes; una sola instancia es punto único de falla. Siguiente: DLQ, pruebas largas y RDS. |
| 27 | Conclusiones | La Saga completa o compensa; la integridad se comprobó con 13.500 transferencias; los datos son recuperables y el acceso es solo HTTPS. Abrir preguntas. |

## Anexo para preguntas · Ulises Estepa

Las diapositivas 28–33 no se exponen en los 10 minutos. Ulises las abre si el profesor pide ver el código o los resultados.

| # | Diapositiva | Cuándo mostrarla |
|---|---|---|
| 28 | Demo completa en AWS por HTTPS | "¿Funciona de verdad en la nube?" |
| 29 | Prueba de carga por HTTPS: 14/14 | "¿Lo probaron con miles de transacciones?" |
| 30 | La Saga verifica antes de compensar | "¿Qué pasa si se pierde la respuesta del crédito?" |
| 31 | Bloqueo del saldo con FOR UPDATE | "¿Cómo evitan que dos transferencias gasten el mismo saldo?" |
| 32 | Idempotencia con Idempotency-Key | "¿Y si el cliente reintenta la misma transferencia?" |
| 33 | Circuit breaker y entrada HTTPS | "¿Cómo se configuró la resiliencia y el puerto seguro?" |

## Preguntas (5 min)

Responde quien expuso ese tema. Ejemplos frecuentes y respuestas breves en [GUION_DEMO.md](../GUION_DEMO.md#preguntas-probables-y-respuestas-por-rol).

Si el profesor pide ver el sistema funcionando, Sergio ejecuta la demo contra AWS (`BASE_URL=https://<url> bash scripts/demo.sh`) o muestra una consulta en el navegador, como `/transferencias?limite=5`.

## Ensayos

Hacer dos ensayos completos con cronómetro y anotar en [EVIDENCIAS.md](../EVIDENCIAS.md) la duración real de cada bloque. Si un bloque se pasa, recortar lo que se dice, no las diapositivas.
