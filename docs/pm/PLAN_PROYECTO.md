# Planificación y seguimiento — Equipo Alan Turing

El proyecto simula transferencias ficticias con dos servicios de dominio, gateway, PostgreSQL, Saga y mensajería. El entorno local y el despliegue EC2 con SQS real ya cuentan con evidencias de validación. Los nombres y roles se mantienen en el [README principal](../../README.md#equipo).

## Responsabilidades

| Área | Entrega y revisión técnica |
|---|---|
| PM | Plan, riesgos, correo, integración de documentos y coordinación de ensayos |
| Dev | API, Saga, resiliencia, mensajería y pruebas funcionales |
| Security | Infraestructura AWS, IAM, secretos, red, logs y control de recursos |
| DB | Modelo, integridad, aislamiento, concurrencia y respaldo/restauración |

El estado de aceptación y la evidencia de cada área se mantienen en una sola [matriz](EVIDENCIAS.md).

## Hitos

| Fecha | Actividad | Responsable | Criterio |
|---|---|---|---|
| 04-dic | Entrega preliminar solicitada por el profesor | PM + todos | [Avance](entrega_04_dic/README.md), diagramas, justificación, API, seguridad/BD, evidencias y presentación |
| 05-dic | Revisión de evidencias integradas | Cada área + PM | Resolver observaciones sobre los registros locales y AWS |
| 06-dic | Primer ensayo propuesto | Todos | Medir exposición/demo y preguntas; registrar acciones |
| 07-dic | Correcciones y continuidad de datos | Cada área | Atender observaciones y completar restauración con consultas de control |
| 08-dic | Revisión cruzada | Todos | Confirmar coherencia entre código, informe, diagramas y pruebas |
| 09-dic | Segundo ensayo propuesto | Todos | Cambiar operador y probar el Plan B |
| 10-dic | Preparación de entrega | PM + todos | Verificar versión, enlaces, archivos y evidencias |
| 11-dic | Entrega y defensa final | Todos | Entregar los materiales según la pauta |

Las fechas de trabajo y ensayos son propuestas sujetas a coordinación. Su realización se registra en la matriz de ensayos y en las actas.

## Coordinación

Se proponen reuniones de 15 minutos los días 3, 5, 7 y 9 de diciembre, con hora por acordar: 3 minutos para avances, 5 para bloqueos, 4 para integración y 3 para acuerdos. Usar la [plantilla de acta](ACTA_REUNION.md) para registrar decisiones, responsables y fechas.

Cada integrante vincula sus contribuciones y evidencia de ejecución. Una tarea pasa a revisión cuando tiene material verificable y se completa cuando el responsable valida su criterio de aceptación. El correo se completa después del envío institucional; los ensayos, después de registrar duración, incidencias y respaldo probado.
