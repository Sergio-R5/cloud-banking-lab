# Registro de riesgos y mitigaciones

Responsable del registro: Ulises Estepa (PM). Corte: 03-12-2026.
Probabilidad e impacto: 1 bajo, 2 medio, 3 alto. Prioridad = P × I: 6–9 alta, 3–4 media, 1–2 baja.
Las valoraciones son estimaciones de planificación, no mediciones de incidentes. Revisión cada dos días y antes de cada ensayo.

| ID | Riesgo y señal de activación | P | I | Prioridad | Mitigación preventiva | Respuesta si ocurre | Responsable | Evidencia / estado |
|---|---|---:|---:|---:|---|---|---|---|
| R01 | Integración tardía: falla `demo.sh` o CI antes del hito | 2 | 3 | 6 alta | Misma revisión de main, Compose y colección Postman; integrar cambios pequeños | Congelar funcionalidades, aislar el primer escenario fallido y corregir con Backend | PM + Backend | Demo local de 48 verificaciones y 6 escenarios adicionales aprobados; conservar seguimiento de integración (#2, #22) |
| R02 | Gasto AWS: recursos activos fuera de sesiones o alerta de presupuesto | 2 | 3 | 6 alta | Security confirma Budget, inventario y horario de uso; no asumir que detener EC2 elimina todo costo | Detener uso, revisar facturación y eliminar recursos del proyecto con respaldo previo | Security | Scripts existentes; Budget real por confirmar (#17) |
| R03 | Dependencia de una persona: otro integrante no puede explicar ni ejecutar un componente | 2 | 3 | 6 alta | Rotar operador de demo y realizar preguntas cruzadas por rol | Transferencia de conocimiento con README y guion antes del ensayo | PM + todos | Dos ensayos y registro pendientes (#7) |
| R04 | Red o AWS falla durante exposición | 2 | 3 | 6 alta | Probar entorno antes; llevar video real y capturas locales sin secretos | Activar Plan B en 30 s y declarar que se muestra una ejecución grabada | PM + Security | Capturas de resiliencia disponibles; video completo pendiente |
| R05 | Credenciales expuestas en commit, pantalla o log | 2 | 3 | 6 alta | `.env` ignorado, SSM SecureString, rol temporal; revisar archivos y capturas antes de publicar | Revocar/rotar secreto, retirar exposición y revisar historial con Security | Security + todos | Controles en código; revisión de cada evidencia pendiente |
| R06 | Timeout ambiguo genera devolución incorrecta | 2 | 3 | 6 alta | Verificar movimientos antes de compensar; idempotencia y advisory lock | Conservar EN_REVISION si no se puede verificar; reconciliar con historial | Backend + Database | Implementación documentada en SAGA.md; validar demo |
| R07 | Débito extremadamente tardío luego de verificación sin movimiento | 1 | 3 | 3 media | Acotar demo de fallas al crédito y explicar limitación; no prometer consistencia productiva completa | Detectar con cuadratura y escalar a revisión manual; no reintentar a ciegas | Backend + Database | Limitación explícita en ARQUITECTURA.md |
| R08 | Pérdida de BD al eliminar EC2/volumen | 2 | 3 | 6 alta | Database prepara y prueba respaldo/restauración; exportar evidencias antes de borrar stack | Restaurar copia probada; si no existe, recrear solo datos ficticios y declarar pérdida | Database + Security | Pendiente #21; EBS tiene DeleteOnTermination |
| R09 | Mensajes duplicados o acumulados en DLQ | 2 | 2 | 4 media | Outbox, event_id único, verificar notificaciones y DLQ | Investigar error, corregir consumidor y reprocesar de forma idempotente | Backend + Security | Diseño disponible; evidencia SQS real pendiente |
| R10 | Informe declara controles sin evidencia de ejecución | 2 | 3 | 6 alta | Matriz requisito/fuente/evidencia; distinguir código, resultado reportado y verificación nueva | Cambiar afirmación por estado pendiente y solicitar evidencia al responsable | PM | Matriz en pm/EVIDENCIAS.md |
| R11 | EC2 sin memoria o compilación lenta: reinicios/OOM | 2 | 2 | 4 media | Security mide memoria y prueba arranque antes; evitar compilación durante exposición | Usar ejecución previa documentada; ajustar tamaño con autorización del equipo y revisar costo | Security + Backend | t3.small definida; capacidad real por medir |
| R12 | Endpoints de laboratorio accesibles desde Internet | 1 | 3 | 3 baja | Solo HTTPS 443 con TLS (puerto 80 cerrado); restringir CidrPermitido a IP del equipo; datos ficticios; mostrar límites académicos | Restringir SG y desactivar fallas al terminar; revisar acceso | Security | Mitigado el 09-12-2026: solo HTTPS 443 con certificado válido; sigue sin autenticación de clientes |

## Criterio de cierre

El responsable adjunta evidencia verificable y el PM registra fecha y riesgo residual. Un issue cerrado o una plantilla de infraestructura no prueba por sí solo que el recurso esté desplegado. Se validó la mitigación de integración con la demo local y las pruebas adicionales del 03-12-2026; las demás acciones requieren su propia evidencia.
