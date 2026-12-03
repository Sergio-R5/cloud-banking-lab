-- Consultas de demostración (PostgreSQL). Ejecútelas con un administrador de
-- lectura, porque abarcan ambos esquemas. No usar con credenciales de servicio.
-- En psql: \set transferencia_id '00000000-0000-0000-0000-000000000000'

-- Outbox pendiente: edad, intentos y error ayudan a detectar problemas de envío.
SELECT id, agregado_id, tipo, creado_en, intentos, ultimo_error
FROM transferencias.outbox WHERE publicado_en IS NULL ORDER BY creado_en;

-- Historial de la saga (sustituir el UUID mediante la variable de psql).
SELECT id, transferencia_id, estado_anterior, estado_nuevo, detalle, fecha
FROM transferencias.transferencia_historial
WHERE transferencia_id = :'transferencia_id'::uuid ORDER BY id;

-- Movimientos de la transferencia; la relación entre esquemas es lógica.
SELECT id, cuenta_id, transferencia_id, tipo, monto, saldo_resultante, creado_en
FROM cuentas.movimientos
WHERE transferencia_id = :'transferencia_id'::uuid ORDER BY id;

-- Notificaciones recibidas por evento, útil para comprobar deduplicación.
SELECT event_id, transferencia_id, tipo_evento, recibida_en
FROM cuentas.notificaciones WHERE transferencia_id = :'transferencia_id'::uuid;
