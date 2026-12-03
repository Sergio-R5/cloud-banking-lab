# Transacciones, bloqueos y cuadratura

### Bloqueos, cuadratura e idempotencia

Cada operación de cuenta adquiere primero `pg_advisory_xact_lock` sobre un
hash del UUID de transferencia y luego bloquea la cuenta con `SELECT ... FOR
UPDATE`. El primero serializa operaciones de una misma transferencia incluso
si afectan distintas cuentas, evitando que crédito y reverso se apliquen a la
vez; el segundo serializa cambios concurrentes de saldo de una cuenta. Ambos
se liberan al finalizar la transacción. La validación de saldo y el CHECK son
capas complementarias; actualización de saldo e inserción del movimiento
se confirman o revierten juntos. La colisión de hashes puede serializar dos
transferencias distintas, sin conferir unicidad al hash.

La suma inicial de cuentas aisladas debe coincidir con la final, después de
que todas las sagas hayan terminado y sin depósitos ni otras operaciones.
Durante una Saga el débito y el crédito son transacciones distintas, por lo
que puede observarse temporalmente una diferencia. `docs/cuadratura.sql`
contiene la consulta ajustable de cuadratura y consultas para la demostración.
La prueba `scripts/probar-concurrencia.ps1` crea dos cuentas ficticias,
lanza solicitudes concurrentes y comprueba resultados y saldos finales.


## Prueba local

Desde la raíz del proyecto con Docker activo y sin fallas simuladas: `powershell -ExecutionPolicy Bypass -File scripts/probar-concurrencia.ps1`. La prueba crea cuentas ficticias persistentes. Las respuestas 422 no se distinguen por motivo; revisar los resultados y las sagas antes de repetir.
