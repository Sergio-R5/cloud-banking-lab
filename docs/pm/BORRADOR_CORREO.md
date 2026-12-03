# Borrador de correo institucional (#3)

Estado: preparado, NO enviado. Confirmar destinatario institucional del profesor. No se ha accedido al correo ni enviado mensajes.

**Para:** Ignacio Briones Santander (confirmar dirección institucional)
**Asunto:** INFO8002 – Cloud Banking Lab – integrantes, roles, alcance y arquitectura

Profesor Ignacio Briones Santander:

Compartimos la conformación de nuestro grupo para el proyecto final Cloud Banking Lab de Computación en la Nube:

- Ulises Estepa (@HectorEstepa): Project Manager.
- Maximiliano Rubio (@Maxghos): Backend Developer.
- Sergio Rubio (@Sergio-R5): Cloud Security Engineer.
- Martín Vera (@MveraB014): Database Engineer.

El alcance es un simulador de transferencias completamente ficticias. Incluye creación de cuentas y consulta de saldo, transferencias con historial, validaciones e idempotencia. La solución utiliza Java 11/Spring Boot, dos microservicios de dominio, un gateway, PostgreSQL con esquemas separados y una Saga orquestada con compensación segura. Incorpora Circuit Breaker, timeout y reintentos acotados, además de Transactional Outbox y eventos mediante Amazon SQS.

La infraestructura definida para AWS utiliza EC2, VPC y Security Groups, IAM de privilegio mínimo, SSM Parameter Store, S3 para evidencias y CloudWatch Logs. PostgreSQL corre en la EC2 para controlar costos. No contempla cuentas ni fondos reales, integración bancaria, Kubernetes ni alta disponibilidad productiva.

Repositorio: https://github.com/Sergio-R5/cloud-banking-lab

Adjuntamos el diagrama de arquitectura. Presentamos esta actualización fuera del hito inicial del 27 de noviembre. Para el 4 de diciembre prepararemos el avance de integración y las pruebas de fallas; la entrega final está prevista para el 11 de diciembre de 2026, conforme a la pauta.

Saludos cordiales,
Ulises Estepa
Project Manager, en representación del grupo

## Antes y después del envío

Adjuntar `docs/diagramas/arquitectura.png` (o su PDF) y revisar nombres/alcance. Si el hito del 4-dic ya ocurrió al usar este texto, actualizar el párrafo temporal con el avance real. Enviar desde la cuenta institucional. Guardar comprobante sin información privada innecesaria y enlazarlo al issue #3. Cerrar ese issue únicamente después del envío efectivo.
