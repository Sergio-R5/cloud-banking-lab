# Avance del 4 de diciembre — Equipo Alan Turing

Material preparado según la comunicación del profesor. El envío debe realizarlo Ulises desde su cuenta institucional; este paquete no acredita el envío.

## Archivos para el correo

1. [Avance preliminar](avance_preliminar.pdf): integrantes y roles, responsabilidades, problema y propuesta de valor, justificación tecnológica, API, seguridad, base de datos, planificación y resultados locales.
2. [Diagramas](diagramas.pdf): arquitectura AWS, arquitectura lógica, modelo de datos y Saga. Elaborados con D2 de Terrastruct; [fuentes e imágenes](../../diagramas/README.md).
3. [Presentación comercial y técnica](../presentacion/presentacion.pdf), con [PowerPoint editable](../presentacion/presentacion.pptx).
4. Evidencias locales: registros de [demo](../validacion/demo-local-20261203.txt), [Maven](../validacion/mvn-verify-local-20261203.txt), [escenarios adicionales](../validacion/pruebas-adicionales-20261203.json) y [recuperación](../validacion/recuperacion-local-20261203.txt). Se adjuntan además las [evidencias AWS publicadas por Seguridad](https://github.com/Sergio-R5/cloud-banking-lab/tree/main/docs/evidencias-aws): demo 48/48, permisos IAM 7/7 y controles de infraestructura.

Texto del mensaje: [correo institucional](../BORRADOR_CORREO.md).

## Correspondencia con lo solicitado

| Solicitud | Material que la cubre |
|---|---|
| Nombre, integrantes y roles | Avance, sección 1; correo |
| Arquitectura AWS | Diagramas, página 1; avance, sección 5 |
| Planificación y responsabilidades | Avance, secciones 1 y 7 |
| Justificación tecnológica | Avance, sección 3; presentación, diapositiva 5 |
| Avances API y microservicios | Avance, sección 4 |
| Seguridad y base de datos | Avance, secciones 5 y 6; diagramas |
| Evidencias de implementación | Avance, sección 8; registros locales |
| Presentación comercial y técnica | Presentación, diapositivas 2–5 y secciones técnicas posteriores |

## Compilar las fuentes LaTeX

Desde este directorio:

```sh
tectonic avance_preliminar.tex
tectonic diagramas.tex
```

Para los diagramas se requieren los PNG de `../../diagramas/`. Conservar la estructura `docs/` al subir a Overleaf o mover las fuentes. Las fechas de ensayos y trabajo posterior son propuestas por coordinar; los registros distinguen pruebas locales con ElasticMQ y validación AWS con Amazon SQS real.
