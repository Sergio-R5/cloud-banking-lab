# Diagramas D2 de Terrastruct

Fuentes editables: `arquitectura.d2`, `red_aws.d2`, `saga.d2` y `modelo_datos.d2`. Cada fuente tiene exportaciones SVG y PNG para informe, correo y presentación. Se usó D2 v0.10.1 con layout ELK y tipografía Arial. No se usó el editor web de Terrastruct ni el motor TALA.

La arquitectura y red representan configuración definida en el repositorio, no evidencia de recursos activos. El modelo distingue relaciones lógicas sin FK. El flujo Saga es un resumen de decisiones y remite a `../SAGA.md` para reconciliación completa.

## Editar y exportar

Instalar D2 desde su [documentación oficial](https://d2lang.com/tour/install/). Desde la raíz del repositorio:

```sh
d2 --layout=elk --pad=25 docs/diagramas/arquitectura.d2 docs/diagramas/arquitectura.svg
d2 --layout=elk --pad=25 docs/diagramas/arquitectura.d2 docs/diagramas/arquitectura.png
```

Repetir para cada nombre. La exportación PNG nativa de D2 puede necesitar un navegador de renderizado. En Windows se puede fijar la fuente agregando `--font-regular=C:/Windows/Fonts/arial.ttf --font-bold=C:/Windows/Fonts/arialbd.ttf`.

Los SVG incluidos mantienen su tipografía embebida para navegadores. En este paquete, el PNG se rasterizó desde el SVG con libvips/Sharp usando Arial instalada, ya que ese rasterizador no carga fuentes WOFF2 embebidas. Revisar de nuevo el texto y los conectores después de cambiar el diseño.
