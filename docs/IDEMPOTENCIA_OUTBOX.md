# Idempotencia y Transactional Outbox

La idempotencia opera en tres niveles: (1) `Idempotency-Key` única y hash de
solicitud: mismos datos devuelven la transferencia existente, datos diferentes
producen conflicto; (2) UNIQUE de movimiento por transferencia y tipo, junto
al control de datos repetidos; (3) `event_id` único y `ON CONFLICT DO NOTHING`
en notificaciones. En el outbox la transición final, historial y evento se
guardan en una transacción local. El publicador selecciona pendientes con
`FOR UPDATE SKIP LOCKED`, envía a SQS y marca `publicado_en` en su transacción.
Si el envío ocurre pero la marca no se confirma, puede haber reenvío: entrega
al menos una vez, no exactamente una vez. La deduplicación del consumidor
impide registrar dos notificaciones para el mismo `event_id`.


## Consultas de demostración

Ejecute `docs/consultas.sql` con un rol autorizado a leer ambos esquemas; defina previamente `transferencia_id` en psql. Consulte el historial, el outbox, los movimientos y las notificaciones. La republicación de un evento ya publicado puede ocasionar una entrega duplicada, que el consumidor identifica por event_id.
