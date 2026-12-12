# Informe técnico en LaTeX (#6)

`informe.tex` es la fuente editable y `informe.pdf` su versión compilada. El informe presenta el laboratorio, sus decisiones de diseño, la metodología y los resultados con redacción técnica dirigida al lector académico. Distingue pruebas locales, evidencia AWS, restauración de base verificada y objetivos todavía pendientes. Incluye comparación Java/Python, costos base y variables, límites de alta disponibilidad y la interfaz de demo validada en local.

## Compilar

Desde este directorio, con Tectonic instalado:

```sh
tectonic informe.tex
```

O usar una distribución LaTeX con `latexmk -xelatex informe.tex`. La primera compilación de Tectonic descarga paquetes. En Overleaf, subir la carpeta `docs` conservando su estructura, seleccionar `informe/informe.tex` como documento principal y XeLaTeX como compilador.

Dependencias relativas: `../diagramas/*.png` y las tres capturas existentes `../evidencias/03-cb-open.png`, `04-cb-half-open.png` y `05-cb-closed-recuperado.png`. No subir solamente el `.tex`.

## Completar antes de entregar

1. Cada rol revisa su sección contra la revisión Git final.
2. Integrar logs y capturas de ejecución real siguiendo `../pm/EVIDENCIAS.md`.
3. Sustituir pendientes por resultados y fuentes verificables. Actualizar corte, commit y portada sin borrar las limitaciones todavía vigentes.
4. Compilar de nuevo y revisar visualmente todas las páginas, tablas, figuras y enlaces.

No editar el PDF directamente. No incorporar secretos ni datos personales a capturas o anexos.
