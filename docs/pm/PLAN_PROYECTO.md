# Plan de proyecto y seguimiento PM

Corte: 03-12-2026 (America/Santiago). Equipo: Alan Turing. PM: Ulises Estepa (@HectorEstepa).
Fuente: pauta UTEM y repositorio, revisión base `d2ec67dcc36668d7d7e5342c8194cb3899e87ece`.

## Alcance y responsables

Simulador académico de transferencias ficticias con cuentas, saldos, historial, Saga, resiliencia, SQS, persistencia por esquema y entrada única. Despliegue previsto en EC2 con PostgreSQL autoadministrado. Fuera del alcance: dinero real, integración bancaria, autenticación bancaria productiva, Kubernetes, alta disponibilidad y RDS obligatorio.

| Integrante | Rol | Issues | Entrega a integrar |
|---|---|---|---|
| Ulises Estepa (@HectorEstepa) | PM | #3–#7 | Plan, riesgos, correo, informe, presentación, guion y control |
| Maximiliano Rubio (@Maxghos) | Backend | #8–#11 | API/Saga, colección, resiliencia y resultados |
| Sergio Rubio (@Sergio-R5) | Cloud Security | #12–#17 | AWS, IAM, secretos, S3, logs y costos |
| Martín Vera (@MveraB014) | Database | #18–#21 | Modelo, integridad, idempotencia, consultas y respaldo probado |

## Hitos y ruta de integración

| Fecha local | Entregable / actividad propuesta | Responsable | Dependencia y criterio de aceptación |
|---|---|---|---|
| 27-nov | Hito 1 de la pauta | PM | Vencido; envío no acreditado. Preparar actualización inmediata con roles, alcance y diagrama |
| 03-dic | Revisar paquete PM y confirmar hora de coordinación | PM | Correo y diagrama preparados; confirmar envío real |
| 04-dic | Avance comercial y técnico solicitado por el profesor | Todos + integración PM | Nombre y roles, arquitectura AWS, responsabilidades, justificación tecnológica, API, seguridad/BD, evidencias y presentación. Material consolidado en entrega_04_dic/ |
| 05-dic | Integrar evidencias de Backend/Security/Database | Cada rol + PM | Fuentes, fecha, revisión Git, ambiente y resultado identificados |
| 06-dic | Ensayo 1 completo propuesto | Todos | Cronometrar 10 min + 5 min preguntas; completar acta y acciones |
| 07-dic | Corregir pendientes de ensayo y completar informe | Cada rol | Resolver fallas prioritarias y validar restauración e IAM |
| 08-dic | Revisión cruzada de informe, diagramas y evidencias | PM + todos | Confirmación técnica de cada sección por su dueño |
| 09-dic | Ensayo 2 completo propuesto | Todos | Cambio de operador; Plan B local probado; todos responden una pregunta |
| 10-dic | Congelar versión de entrega y verificar enlaces/archivos | PM | SHA final, PDF legible, README reproducible, evidencias sin secretos |
| 11-dic | Entrega y presentación final | Todos | Subir informe/código/presentación y conservar comprobante |

Fechas de ensayos y reuniones propuestas: requieren acuerdo del equipo. No hay reuniones realizadas ni ensayos acreditados en estos documentos.

## Coordinación cada dos días (#4)

Propuesta de reuniones cortas: 03, 05, 07 y 09 de diciembre, 15 minutos; hora por acordar. El 11-dic se hace control previo a la presentación según horario docente. No se crearon invitaciones ni recordatorios.

Agenda: 3 min avances con enlaces; 5 min bloqueos; 4 min integración/evidencias; 3 min acuerdos con responsable y fecha. Registrar el acta real usando ACTA_REUNION.md y copiar acuerdos al issue #4 cuando el PM los apruebe.

Flujo del tablero: Backlog → Todo → In progress → In review → Done. Para pasar a In review: artefacto, instrucciones y evidencia. Para Done: revisión del responsable técnico y criterio del issue satisfecho. El PM revisa responsables existentes, dependencias y milestones en cada reunión. No duplicar asignaciones ni cerrar issues solo por tener un borrador.

## Estado PM del corte

| Issue | Material preparado | Pendiente para cierre |
|---|---|---|
| #3 | BORRADOR_CORREO.md + arquitectura D2 exportada | Revisar destinatario y enviar desde correo institucional; guardar comprobante |
| #4 | Este plan, plantilla de acta y control de participación | Acordar hora; realizar seguimiento real y registrar acuerdos/evidencias |
| #5 | docs/RIESGOS.md | Revisión continua; la creación del registro satisface el entregable inicial |
| #6 | Informe LaTeX/PDF integrado y compilado con todas las secciones; issue completado | Incorporar futuras evidencias AWS y respaldo conforme avancen los responsables |
| #7 | Presentación, guion, preguntas y Plan B | Ejecutar dos ensayos completos y grabar respaldo real |

## Participación verificable

Cada integrante vincula sus commits/PR, comentario técnico y evidencia de ejecución propia. El PM consolida enlaces sin atribuir a compañeros acciones que no hayan realizado. La ayuda de herramientas debe respetar las reglas académicas que establezca el docente.

| Rol | Evidencia mínima a registrar antes del 10-dic |
|---|---|
| PM | PR de documentos, actas reales, control de riesgos y revisión de entrega |
| Backend | PR técnico + ejecución reproducible de Saga y errores |
| Security | Recursos reales + prueba permitido/denegado + logs y costos |
| Database | Consultas de integridad + aislamiento + restauración probada |
