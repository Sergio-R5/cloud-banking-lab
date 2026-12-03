# Correo de entrega de avance preliminar

Estado: preparado para copiar y enviar desde la cuenta institucional. Destinatario: confirmar dirección de Ignacio Briones Santander. Los archivos adjuntos se detallan al final. El mensaje no ha sido enviado.

**Para:** Ignacio Briones Santander (confirmar dirección institucional)
**Asunto:** INFO8002 – Avance del 4 de diciembre – Equipo Alan Turing – Cloud Banking Lab

Profesor Ignacio Briones Santander:

Junto con saludar, compartimos el avance preliminar solicitado para el viernes 4 de diciembre de nuestro proyecto **Cloud Banking Lab**, desarrollado por el **Equipo Alan Turing**, nombre elegido en reconocimiento a sus contribuciones a la computación.

- Ulises Estepa: Project Manager (PM).
- Maximiliano Rubio: Desarrollador (Dev).
- Sergio Rubio: Especialista de Seguridad (Security).
- Martín Vera: Especialista de Base de Datos (DB).

El laboratorio simula cuentas y transferencias con fondos ficticios para estudiar cómo mantener la consistencia de los datos cuando falla un servicio. Su propuesta de valor es ofrecer una demostración reproducible, dirigida al aprendizaje de sistemas distribuidos, que permita observar y verificar transferencias exitosas, rechazos, compensaciones y recuperación.

Seleccionamos **Java con Spring Boot**, con microservicios en contenedores, por su integración con APIs REST, validaciones, transacciones en PostgreSQL y pruebas automatizadas. Docker permite reproducir el entorno y preparar su ejecución en EC2. La justificación y el alcance de esta elección se desarrollan en el avance adjunto.

La API ya permite crear cuentas, consultar saldos y movimientos, solicitar transferencias y revisar su historial. Se validaron localmente **48 verificaciones funcionales, 11 pruebas unitarias y 6 escenarios adicionales**, todos aprobados. La mensajería local utiliza ElasticMQ como emulador de SQS.

Adjuntamos la planificación y distribución de responsabilidades, los diagramas de arquitectura AWS y datos, el diseño de seguridad y la presentación comercial y técnica preliminar. La infraestructura definida contempla VPC, EC2, IAM, SSM, SQS, S3 y CloudWatch; PostgreSQL utiliza esquemas y usuarios separados. Además de las pruebas locales, el área de Seguridad publicó la demostración en EC2 con Amazon SQS real: 48 verificaciones aprobadas y 7 de 7 comprobaciones de permisos IAM. Se adjuntan los registros publicados con identificadores enmascarados. La restauración desde respaldos continúa como validación pendiente.

Repositorio: https://github.com/Sergio-R5/cloud-banking-lab

Documentación y avance de integración: https://github.com/Sergio-R5/cloud-banking-lab/pull/26

**Archivos adjuntos:**

1. `01_Avance_preliminar_Equipo_Alan_Turing.pdf`: integrantes, responsabilidades, propuesta de valor, justificación tecnológica, avances y planificación.
2. `02_Diagramas_Cloud_Banking_Lab.pdf`: arquitectura lógica, arquitectura AWS, modelo de datos y flujo Saga.
3. `03_Presentacion_preliminar.pdf`: presentación comercial y técnica.
4. `04_Evidencias_implementacion.zip`: resultados y registros de las pruebas locales y de la validación AWS aportada por Seguridad.

Quedamos atentos a sus observaciones para orientar la siguiente etapa del proyecto.

Saludos cordiales,
Ulises Estepa
Project Manager, Equipo Alan Turing

## Indicaciones para el envío — no copiar esta sección al mensaje

Adjuntar los cuatro archivos indicados, confirmar el destinatario institucional y revisar los nombres de los integrantes. Conservar el comprobante del envío y registrarlo en el seguimiento del proyecto. El estado de la actividad de envío solo se completa después de enviar efectivamente el correo.
