# Presentación Cloud Banking Lab

La presentación comercial y técnica preliminar del Equipo Alan Turing resume el informe. Sus 25 diapositivas explican el problema, el valor educativo, la selección tecnológica, el funcionamiento y los resultados, con el diseño AWS minimalista.

- [PowerPoint editable](presentacion.pptx): textos, formas y notas del expositor.
- [PDF para compartir](presentacion.pdf): conserva la apariencia sin depender de las fuentes instaladas.
- [Arquitectura en D2 de Terrastruct](../../diagramas/presentacion_arquitectura.d2) y [SVG](../../diagramas/presentacion_arquitectura.svg): fuentes del diagrama de la diapositiva 6. En el PowerPoint se inserta un PNG incrustado, sin enlaces externos ni versiones SVG alternativas.

## Secuencia

| Diapositivas | Contenido |
|---|---|
| 1–6 | Portada, introducción, propuesta de valor, objetivos, tecnología y **Java frente a Python medido** |
| 7–11 | Arquitectura, **justificación del API Gateway**, transferencia exitosa, datos y API |
| 12–14 | Saga, resiliencia y notificaciones |
| 15–17 | Infraestructura AWS, prueba de permisos IAM y **acceso solo por HTTPS (puerto 443)** |
| 18–22 | Método de evaluación, resultados funcionales, concurrencia, **carga en AWS (13.500 transferencias)** y recuperación |
| 23 | **Costo frente a alternativas en AWS** |
| 24–25 | Limitaciones y conclusiones |

La paleta usa azul #232F3E, naranja #FF9900, blanco y gris claro. Las fuentes son Inter y JetBrains Mono; si el equipo no las tiene, se pueden instalar desde sus distribuciones oficiales: [Inter](https://github.com/rsms/inter/releases/tag/v4.1) y [JetBrains Mono](https://github.com/JetBrains/JetBrainsMono).

Los ejemplos ilustrativos se identifican como tales. Los resultados medidos proceden de la validación local documentada: 48 verificaciones funcionales, 11 pruebas unitarias y 6 escenarios adicionales. Las 150 solicitudes de concurrencia se ejecutaron en tres rondas de 50, con 12 trabajadores por ronda. La infraestructura AWS también se validó en operación: la misma demo obtuvo 48/48 contra la EC2 con Amazon SQS real y la prueba de permisos IAM dio 7/7 (ver `docs/evidencias-aws/`).

Las notas contienen indicaciones para exponer y enlaces de respaldo. Antes de presentar, ensayar la selección y el ritmo de las diapositivas junto con el [guion de demostración](../GUION_DEMO.md).

Las diapositivas 6, 8, 17, 21 y 23 se agregaron tras la revisión del segundo hito; sus cifras y fuentes están en [docs/mejoras/INFORME_MEJORAS.md](../../mejoras/INFORME_MEJORAS.md).
