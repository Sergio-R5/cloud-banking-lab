# Demo web NubeBank

La interfaz consume los microservicios reales a través del gateway. Usa HTML, CSS y JavaScript estáticos, sin CDN, compilación de frontend ni servidor Node en producción. Node y Playwright se usan únicamente para las pruebas de navegador.

## Ejecutar en local

Desde la raíz del repositorio, con Docker Desktop funcionando:

```bash
cp .env.example .env
# Cambiar las cuatro contraseñas/tokens de ejemplo antes de iniciar.
docker compose -f docker-compose.yml -f docker-compose.demo.yml up -d --build
```

Abrir **http://localhost:8090/demo/**. Esperar a que indique «API disponible». El gateway conserva `localhost:8080`; `8090` sirve la interfaz y reenvía la API bajo el mismo origen, sin CORS. Para detener sin borrar cuentas:

```bash
docker compose -f docker-compose.yml -f docker-compose.demo.yml down
```

La interfaz recuerda solo los IDs de esta sesión en `localStorage`; no lista todas las cuentas del sistema ni autentica un cliente. Se puede recuperar una cuenta por su ID. El token de administración se introduce en el panel del expositor y permanece únicamente en memoria/DOM mientras la página está abierta. No se incluye en archivos estáticos ni en el almacenamiento del navegador.

## Recorrido de 3–4 minutos

| Caso | Acción y evidencia |
|---|---|
| Éxito | Crear A con 1000 y B con 0. Transferir 100. Mostrar A=900, B=100 y los movimientos. |
| Fondos insuficientes | Pulsar «Nueva operación» y solicitar 10000. Ver RECHAZADA/422 y saldo conservado. |
| Repetición | Volver a una operación de 100 con clave nueva, enviarla y repetir sin cambiar la clave. Ver el mismo UUID y un único débito. |
| Conflicto | Cambiar el monto conservando la clave anterior. Ver HTTP 409, sin otro débito. |
| Idempotencia concurrente | Ejecutar «Probar idempotencia». Crea cuentas nuevas y envía cinco solicitudes simultáneas con una clave. Comprueba UUID, débito y saldos reales. Algunas respuestas iniciales pueden ser 202: consulta el UUID hasta conocer su resultado. |
| Cuenta compartida | Ejecutar «Probar concurrencia». Veinte solicitudes de 100 compiten por 1000. Con cuentas aisladas y sin fallas, se esperan 10 completadas y 10 rechazos por fondos; el total se mantiene en 1000. |
| Falla y compensación | Ingresar el token fuera de la proyección. Activar «Falla de crédito», iniciar una operación nueva y revisar COMPENSADA, reverso e historial. Después restaurar modo normal y reiniciar circuitos. |
| Timeout y recuperación | Activar crédito lento y transferir con clave nueva. Consultar el UUID de cualquier 202 hasta estado final. Restaurar modo normal al terminar. No interpretar una respuesta perdida como transferencia inexistente. |

Los botones de laboratorio modifican datos ficticios y crean cuentas. Los modos ERROR/LENTO afectan a todo el servicio: ejecutar con un único expositor, sin otras pruebas simultáneas. Los resultados se calculan desde las respuestas, los movimientos y los saldos. No se prefijan las aprobaciones ni se ocultan resultados inesperados.

Antes de presentar: restaurar modo normal, comprobar conexión y certificado, ensayar el recorrido con cronómetro y guardar un video de respaldo de una ejecución real. No registrar el token. No restaurar una base activa durante la exposición: mostrar la evidencia de restauración en la base separada.

## Prueba automatizada de navegador

Con el stack anterior levantado y Node instalado:

```bash
cd frontend
npm install
npx playwright install chromium
npm test
```

En Windows, la prueba usa Edge instalado de forma predeterminada; en Linux usa Chromium de Playwright. `BROWSER_CHANNEL` permite elegir un canal instalado. `DEMO_URL` cambia el origen y `FRONTEND_EVIDENCE_DIR` el directorio de resultados. Lee `ADMIN_TOKEN` del entorno o del `.env` de la raíz, sin imprimirlo. Ejecutar solo contra un entorno de demo aislado, porque prueba fallas globales y crea cuentas. La prueba restaura modo normal en un bloque `finally`.

El registro revisado se conserva en [validación local](pm/validacion/frontend-local.json). Incluye casos funcionales, idempotencia, concurrencia, compensación, timeout, controles de acceso, persistencia de IDs, vista móvil y ausencia de errores JavaScript. Capturas: [escritorio](pm/validacion/frontend-escritorio.png) y [móvil](pm/validacion/frontend-movil.png). Son pruebas locales, no evidencia de publicación nueva en AWS.

## Actualizar la EC2 existente por Systems Manager

Esta rama prepara la configuración AWS; **la interfaz nueva no se desplegó en AWS durante la validación local**. No hace falta añadir otra instancia, ALB o NAT. El costo de recursos y tráfico continúa formando parte de la EC2 existente.

Después de revisar e integrar el PR, abrir Session Manager en la EC2 actual. Comprobar que `/opt/cloud-banking-lab` no tenga cambios locales que se puedan perder y actualizar a la revisión aprobada:

```bash
cd /opt/cloud-banking-lab
sudo git status --short
sudo git fetch origin
sudo git merge --ff-only origin/main
sudo docker compose -f docker-compose.yml -f docker-compose.aws.yml config --quiet
sudo docker compose -f docker-compose.yml -f docker-compose.aws.yml run --rm --no-deps tls \
  caddy validate --config /etc/caddy/Caddyfile
sudo docker compose -f docker-compose.yml -f docker-compose.aws.yml up -d --no-deps --force-recreate tls
```

Si se desea una prueba previa a la integración, actualizar deliberadamente a la rama aprobada en lugar de `origin/main`, sin descartar cambios locales. Revisar primero su diff. Los comandos recrean solo Caddy, con un montaje de `frontend/public/` de solo lectura; conservan los volúmenes de certificados y PostgreSQL. No ejecutar `down -v` ni reprovisionar el stack para añadir archivos estáticos: el repositorio documenta que resolver otra AMI podría reemplazar la instancia y cambiar IP/URL.

Abrir **https://DOMINIO-ACTUAL/demo/** con el certificado validado por el navegador. Verificar creación, transferencia, historial, modo normal y scripts existentes. No usar `curl -k` para dar por validado el certificado. Revisar logs de `tls`, `gateway`, `cuentas` y `transferencias` si ocurre un error. En caso de rollback, recuperar de Git las versiones anteriores de `infra/aws/Caddyfile` y `docker-compose.aws.yml` y recrear únicamente `tls`; no restaurar la base para revertir la interfaz.

La configuración sirve solo `frontend/public/`, conserva las rutas `/cuentas`, `/transferencias`, `/admin` y `/actuator`, y redirige `/demo` a `/demo/`. Los archivos de pruebas y dependencias quedan fuera del directorio publicado. Un archivo inexistente responde 404. Fuentes: [Caddy handle_path](https://caddyserver.com/docs/caddyfile/directives/handle_path) y [file_server](https://caddyserver.com/docs/caddyfile/directives/file_server).
