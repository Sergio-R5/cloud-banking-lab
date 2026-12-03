#!/usr/bin/env bash
# Ejecutar desde la raíz con Docker Compose y migraciones ya iniciadas.
set -euo pipefail
echo 'Comprobando privilegios efectivos de cuentas_app...'
resultado=$(docker compose exec -T postgres sh -c 'psql -X -A -t -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"' <<'SQL'
SET ROLE cuentas_app;
SELECT has_schema_privilege(current_user, 'cuentas', 'USAGE')
   AND has_table_privilege(current_user, 'cuentas.cuentas', 'SELECT')
   AND NOT has_schema_privilege(current_user, 'transferencias', 'USAGE')
   AND NOT has_table_privilege(current_user, (SELECT c.oid FROM pg_catalog.pg_class c JOIN pg_catalog.pg_namespace n ON n.oid = c.relnamespace WHERE n.nspname = 'transferencias' AND c.relname = 'transferencias'), 'SELECT');
SELECT count(*) >= 0 FROM cuentas.cuentas;
SQL
)
if [ "$(printf '%s\n' "$resultado" | grep -c '^t$')" -ne 2 ]; then
  echo "FALLO: privilegios inesperados: $resultado" >&2; exit 1
fi
echo 'OK: lectura de cuentas permitida y privilegios de transferencias denegados.'
# Se comprueba que la consulta falla específicamente por permisos, no por otro error.
salida=$(docker compose exec -T postgres sh -c 'psql -X -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"' 2>&1 <<'SQL'
SET ROLE cuentas_app;
SELECT * FROM transferencias.transferencias LIMIT 1;
SQL
) && { echo 'FALLO: lectura indebida permitida' >&2; exit 1; }
if ! printf '%s\n' "$salida" | grep -qiE 'permission denied|permiso denegado'; then
  echo "FALLO inesperado: $salida" >&2; exit 1
fi
echo 'OK: SELECT sobre transferencias rechazado por permisos.'
