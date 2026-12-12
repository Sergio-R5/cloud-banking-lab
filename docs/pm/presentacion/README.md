# Presentación Cloud Banking Lab

La presentación comercial y técnica preliminar del Equipo Alan Turing resume el informe. Conserva el diseño AWS minimalista e incluye 31 diapositivas principales y 6 de anexo. Explica el problema bancario, alcance académico, selección tecnológica, resultados y límites, costos base/variables y recorrido de demo web. El guion selecciona diapositivas para reservar tiempo a la demostración.

- [PowerPoint editable](presentacion.pptx): textos, formas y notas del expositor.
- [PDF para compartir](presentacion.pdf): conserva la apariencia sin depender de las fuentes instaladas.
- [Arquitectura en D2 de Terrastruct](../../diagramas/presentacion_arquitectura.d2) y [SVG](../../diagramas/presentacion_arquitectura.svg): fuentes del diagrama de la diapositiva de componentes. En el PowerPoint se inserta un PNG incrustado, sin enlaces externos ni versiones SVG alternativas.

## Secuencia por rol

La presentación está dividida por integrante: cada diapositiva muestra arriba a la derecha quién la expone, y las notas del expositor indican el tiempo. El guion completo está en [GUION_POR_ROL.md](GUION_POR_ROL.md).

| Diapositivas | Expone | Contenido |
|---|---|---|
| 1–5 | Ulises Estepa · Project Manager | Portada, quién expone cada parte, introducción, propuesta de valor y objetivos |
| 6–14 | Maximiliano Rubio · Backend | Java, **Java frente a Python medido**, arquitectura, **API Gateway**, flujo, API, Saga, resiliencia y notificaciones |
| 15–21 | Martín Vera · Base de datos | Modelo, elección de PostgreSQL, validación, resultados, concurrencia, recuperación y respaldos |
| 22–28 | Sergio Rubio · Cloud Security | Infraestructura AWS, permisos IAM, **HTTPS 443**, **carga en AWS** y **evaluación económica con cinco presupuestos calculados** |
| 29 | Ulises opera; Dev y DB explican | Demo web: cuentas, transferencias, repetición, concurrencia y recuperación |
| 30–31 | Ulises Estepa · Project Manager | Limitaciones y conclusiones |
| 32–37 | Ulises Estepa · Project Manager | **Anexo para preguntas:** capturas de la demo y de la prueba de carga en AWS por HTTPS, y del código de la Saga, el bloqueo del saldo, la idempotencia, el circuit breaker y HTTPS ([capturas/](capturas/)) |

La paleta usa azul #232F3E, naranja #FF9900, blanco y gris claro. Las fuentes son Inter y JetBrains Mono; si el equipo no las tiene, se pueden instalar desde sus distribuciones oficiales: [Inter](https://github.com/rsms/inter/releases/tag/v4.1) y [JetBrains Mono](https://github.com/JetBrains/JetBrainsMono).

Los ejemplos ilustrativos se identifican como tales. Los resultados medidos proceden de la validación local documentada: 48 verificaciones funcionales, 11 pruebas unitarias y 6 escenarios adicionales. Las 150 solicitudes de concurrencia se ejecutaron en tres rondas de 50, con 12 trabajadores por ronda. La infraestructura AWS también se validó en operación: la misma demo obtuvo 48/48 contra la EC2 con Amazon SQS real y la prueba de permisos IAM dio 7/7 (ver `docs/evidencias-aws/`).

Las notas contienen indicaciones para exponer y enlaces de respaldo. Antes de presentar, ensayar la selección y el ritmo de las diapositivas junto con el [guion de demostración](../GUION_DEMO.md).

Las diapositivas de Java frente a Python, API Gateway, HTTPS, carga, respaldos y costos se agregaron tras la revisión del segundo hito; sus cifras y fuentes están en [docs/mejoras/INFORME_MEJORAS.md](../../mejoras/INFORME_MEJORAS.md).

La defensa de Java se apoya en contratos tipados, transacciones declarativas y resiliencia integrada. La base es PostgreSQL 16, justificada frente a MySQL y DynamoDB. La tabla económica es editable y se reproduce con `python scripts/estimar-costos.py --verificar`; distingue costo directo, provisión y margen.
