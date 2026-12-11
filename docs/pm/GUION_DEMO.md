# Guion de exposición, demo y defensa (#7)

Tiempo objetivo: 10 minutos de exposición/demo y 5 de preguntas. Fechas de ensayo propuestas: 6 y 9 de diciembre. Todos los tiempos siguientes son un presupuesto, no tiempos medidos.

## Preparación antes de entrar

1. Confirmar misma revisión Git y ambiente, gateway sano y acceso al token sin mostrarlo. Usar terminal con letra grande, comandos sin `set -x` y solo datos ficticios.
2. Compilar y levantar antes de la exposición. Validar `demo.sh` completo, código de salida y log. Una ejecución exitosa previa no reemplaza la demo en vivo.
3. Tener dos terminales: operación y logs filtrados por cid; Postman disponible para solicitudes puntuales. Cerrar ventanas de SSM/secretos.
4. Copiar a disco local PDF, diagramas, capturas y video real de respaldo; probar su reproducción sin red. No depender de S3 durante el Plan B.
5. Un operador ejecuta `bash scripts/demo.sh` desde la raíz con entorno configurado. En AWS usar BASE_URL y ADMIN_TOKEN según README, sin imprimir el secreto. No lanzar dos scripts a la vez.

## Demo en vivo (si se pide)

La exposición principal sigue el [guion por rol](presentacion/GUION_POR_ROL.md). Esta secuencia sirve si el profesor pide la demo completa en vivo.

| Tiempo | Quién | Material / qué mostrar | Qué explicar y transición |
|---|---|---|---|
| 0:00–0:40 | PM | Portada e introducción | “Cloud Banking Lab es un laboratorio que simula transferencias entre cuentas con fondos ficticios. Buscamos aprender cómo colaboran varios servicios y qué ocurre cuando uno falla. Si A transfiere 100 a B, el sistema debe descontar y abonar ese monto, o devolverlo sin duplicarlo.” |
| 0:40–1:25 | PM | Arquitectura y alcance | Gateway único, dos servicios de dominio, esquemas separados, SQS. Una EC2 limita costos y disponibilidad. Ceder a Backend |
| 1:25–2:15 | Backend | Saga y resiliencia | Estado persistido, verificar antes de compensar, tres intentos totales, circuito de créditos separado |
| 2:15–3:05 | Database | Modelo de datos | Transacción local, bloqueo de cuenta, unicidad por transferencia/tipo y event_id. Total inicial de esta ejecución: 105000 |
| 3:05–3:55 | Security | Diagrama de red y controles reales disponibles | Solo HTTPS 443 (80 cerrado), sin 22, rol temporal, SSM y logs. Mostrar solo evidencias reales y su fecha |
| 3:55–4:20 | Backend (operador) | Ejecutar demo.sh; pasos 0–3 | Espera de salud, cuentas nuevas, saldos y validaciones. No leer todo el log |
| 4:20–5:00 | Backend + Database | Pasos 4–6 | A 100000/B 5000 pasan a 70000/35000. Rechazo mantiene saldo. Misma key devuelve mismo UUID; otro monto 409 |
| 5:00–5:45 | Backend | Paso 7 | Destino bloqueado: débito y reverso de la misma transferencia. COMPENSADA no significa pago al destino |
| 5:45–6:35 | Backend | Paso 8 | Crédito tarda 4 s, lectura corta a 2 s. Consultar movimientos evita devolver dinero si ya se acreditó |
| 6:35–7:40 | Backend | Paso 9 y logs | ERROR 503, retry, CB OPEN y fallo rápido. Durante espera 17 s, explicar HALF_OPEN y dos sondeos |
| 7:40–8:30 | Database + Security | Paso 10, outbox/notificaciones y SQS | Publicación posterior al commit, entrega al menos una vez, event_id evita notificación duplicada |
| 8:30–9:10 | Security | Pasos 11–12 | 403 interno, 401 admin sin token, historial/cid; enlazar con CloudWatch si está disponible |
| 9:10–10:00 | PM | Resultado y límites | Mostrar resultado real y log. Informar incidencias si existen. Concluir con alcance académico y mejoras pendientes |

El script avanza automáticamente. Estos bloques indican qué comentar cuando aparezca la salida, no pausas implementadas. En los ensayos medir su duración real y ajustar el relato; si termina antes, usar el log recién generado para resaltar escenarios. No modificar el script para saltar verificaciones ni afirmar que una captura antigua acaba de ejecutarse.

La presentación sigue este relato: qué simula el laboratorio, cómo entra una solicitud, cómo se coordinan los saldos, qué ocurre ante una falla y qué resultados se obtuvieron. Antes de usar términos técnicos, explicar que débito significa descontar del origen, crédito significa abonar al destino y reverso significa devolver el monto. La Saga es el mecanismo que coordina esos pasos; la idempotencia permite repetir una solicitud sin repetir sus efectos.

## Plan B concreto

Disparador: gateway sin respuesta o red/terminal bloqueada durante 30 s. PM dice: “La conexión en vivo falló. Mostraremos la ejecución de respaldo, identificada con su fecha y revisión”. Operador abre video local (objetivo 2 min, grabar antes) o capturas ordenadas: saldos, rechazo, duplicado, compensación, timeout, circuito, evento y logs. Backend explica la misma secuencia, Security muestra evidencias guardadas y PM declara qué quedó sin demostrar en vivo. Una sola tentativa de reconexión en segundo plano. El video todavía debe grabarse y probarse; no está incluido como evidencia ficticia.

## Preguntas probables y respuestas por rol

| Rol | Pregunta | Respuesta breve defendible |
|---|---|---|
| PM | ¿Cómo distribuyeron y verificaron el trabajo? | Issues por rol, milestones y criterios de aceptación. Mostrar PR/actas reales; un documento planeado no acredita reunión |
| PM | ¿Qué bloquea la entrega? | Validación local y en AWS ya aprobadas (48/48 en ambos entornos, IAM 7/7); queda pendiente respaldo/restauración y que cada dueño confirme su sección |
| PM | ¿Por qué una sola EC2? | Reduce complejidad del laboratorio. Concentra fallas y limita escalabilidad; la pauta permite BD autoadministrada |
| Backend | ¿Por qué Saga y no una transacción global? | Cada servicio es dueño de sus datos. La Saga coordina transacciones locales y estados para resolver fallas |
| Backend | ¿Por qué verificar antes de compensar? | Un timeout puede ocultar un crédito ya aplicado. Verificar movimientos y serializar crédito/reverso evita una devolución incorrecta |
| Backend | ¿Tres reintentos? | Son tres intentos totales: inicial y hasta dos reintentos con esperas 300/600 ms. OPEN puede detener antes |
| Backend | ¿Qué ocurre si todo está caído? | Mantener EN_REVISION cuando no se puede verificar; recuperación posterior. No prometer resolución inmediata |
| Security | ¿Quién accede a AWS? | El rol de instancia usa credenciales temporales y permisos acotados; Session Manager administra sin puerto 22 |
| Security | ¿Por qué HTTPS y no el puerto 80? | Con HTTP los montos y el token viajan en texto plano. Ahora solo entra HTTPS 443 con TLS 1.3 y certificado de Let's Encrypt; el 80 está cerrado. Falta autenticación de clientes para un banco real |
| Security | ¿Un issue cerrado prueba que AWS funciona? | No. Mostrar recursos y logs reales con fecha, además de la plantilla |
| Database | ¿Cómo evitan saldo negativo? | Bloqueo SELECT FOR UPDATE, validación y CHECK saldo>=0 en transacción local |
| Database | ¿Qué protege cada idempotencia? | Key evita duplicar solicitud; transferencia/tipo evita duplicar dinero; event_id evita duplicar consumo |
| Database | ¿SQS garantiza una sola entrega? | No, se admite al menos una vez y se deduplica. El outbox puede reenviar si cae tras envío antes de marcar publicado |
| Database | ¿Se conserva siempre la suma de saldos? | En reposo, tras completar o compensar. Entre débito y crédito/reverso puede bajar temporalmente; incluir operaciones en tránsito en una auditoría |
| Database | ¿Cómo restauraron? | Mostrar prueba real del issue #21. Mientras falte, explicar el procedimiento como pendiente |

## Criterio de aprobación de ensayo

Completar las filas de EVIDENCIAS.md solo con duración real, participantes, log y fallas. Cada integrante responde al menos una pregunta de su rol y otra de un compañero. Ensayo 2 prueba también Plan B. Registrar acciones correctivas con dueño y fecha; no marcar los dos ensayos como hechos por disponer de este guion.
