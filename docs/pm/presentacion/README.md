# Presentación Cloud Banking Lab

La presentación introduce el laboratorio como un simulador de transferencias entre cuentas con fondos ficticios. A continuación explica el recorrido de una solicitud, la recuperación ante fallas, la prevención de duplicados, la infraestructura AWS y los resultados locales. Mantiene diez diapositivas con el diseño AWS minimalista.

- [PowerPoint editable](presentacion.pptx): textos, formas, iconos y notas del expositor.
- [PDF para compartir](presentacion.pdf): conserva la apariencia sin depender de las fuentes instaladas.
- [Arquitectura en D2 de Terrastruct](../../diagramas/presentacion_arquitectura.d2) y [SVG](../../diagramas/presentacion_arquitectura.svg): fuente del diagrama vectorial insertado en la diapositiva 3.

La paleta usa azul #232F3E, naranja #FF9900, blanco y gris claro. Las fuentes son Inter y JetBrains Mono; si el equipo no las tiene, se pueden instalar desde sus distribuciones oficiales: [Inter](https://github.com/rsms/inter/releases/tag/v4.1) y [JetBrains Mono](https://github.com/JetBrains/JetBrainsMono).

La captura de la diapositiva 8 procede de `docs/evidencias/03-cb-open.png`. Los resultados de la diapositiva 9 corresponden a las 48 verificaciones de la demo, 11 pruebas unitarias y 6 escenarios adicionales documentados en el repositorio. Las 150 solicitudes de concurrencia se ejecutaron en tres rondas de 50, con 12 trabajadores por ronda. Los controles de AWS se presentan como infraestructura definida en código; la validación local no acredita un despliegue AWS.

Las notas conservan la distribución por rol y los enlaces de respaldo. Antes de exponer, realizar los ensayos del [guion](../GUION_DEMO.md).
