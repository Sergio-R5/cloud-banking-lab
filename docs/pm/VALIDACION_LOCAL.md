# Validación local del issue #2

**Resultado: 48 verificaciones correctas, cero fallas, código de salida 0.**

Ejecución asistida en el PC de Ulises Estepa el **03-12-2026, de 14:28:42 a 14:29:34 (America/Santiago)**. Duración de `demo.sh`: 51,98 segundos (no incluye descarga, compilación ni arranque).

- Revisión ejecutada: `4642c03affa8c2e9348f9c3dc888742b6801e451`. Los cambios posteriores agregan esta evidencia y actualizan documentación.
- Entorno: Windows, Docker Desktop 4.43.2, Engine 28.3.2, Compose 2.38.2 y Git Bash.
- Servicios: gateway, cuentas, transferencias, PostgreSQL 16 y ElasticMQ.
- Dirección base: `http://localhost:8080`.
- Mensajería **local emulada con ElasticMQ**. Esta prueba no acredita Amazon SQS real ni despliegue AWS.

## Procedimiento ejecutado

Docker Desktop estaba apagado y se inició. Se generó un `.env` local con valores aleatorios, ignorado por Git. Desde la raíz de la copia local se ejecutó:

```sh
docker compose up -d --build
bash scripts/demo.sh
```

Los cinco contenedores quedaron activos; PostgreSQL reportó estado healthy. Solo el gateway publicó puerto al host: 8080. Docker compiló las imágenes con Maven dentro del contenedor; el Dockerfile omite las pruebas unitarias durante ese build. La validación local aquí registrada es la demo integrada, no una ejecución local adicional de `mvn verify`.

## Casos comprobados

Validaciones HTTP, creación y saldo, transferencia exitosa, fondos insuficientes, repetición idempotente y conflicto 409, compensación con destino bloqueado, timeout ambiguo confirmado tras verificar, circuito abierto y recuperado, evento consumido y duplicado ignorado, rutas internas bloqueadas, administración sin token e historial.

Al final: cuentas 1/2/3 con saldos **67000 / 38000 / 0**. Total ficticio: **105000**, igual al inicial de estas tres cuentas. El script produjo:

```text
TODAS LAS VERIFICACIONES PASARON
```

Evidencias: [log íntegro de la demo](validacion/demo-local-20261203.txt) y [resumen de ejecución](validacion/resultado-local.json). El log original permanece en `evidencias/demo-20261203-142842.log`, ignorado por Git. Se comprobó que los valores privados de `.env` no aparezcan en el archivo publicado.

## Estado y uso posterior

La API quedó levantada para revisión. Una consulta de ejemplo es `GET http://localhost:8080/cuentas/1/saldo`. No hay interfaz web en la raíz. Para detener el entorno conservando los datos:

```sh
docker compose down
```

El resultado acredita el entorno local de este PC. El issue #2 pide que cada integrante lo ejecute en su equipo, por lo que no corresponde cerrar la tarea colectiva solo con esta ejecución. Los dos ensayos de exposición siguen pendientes. El despliegue AWS ya se validó por separado (ver `docs/evidencias-aws/`).
