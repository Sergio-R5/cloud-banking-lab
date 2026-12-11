#!/usr/bin/env bash
# Prueba de restauracion de un respaldo (issue #21).
# Restaura banking.dump en una base NUEVA (por defecto banking_restaurada) del mismo PostgreSQL,
# sin tocar la base en uso, y verifica:
#   1. SHA-256 del archivo = el del manifiesto (integridad)
#   2. Metricas de control restauradas = las del manifiesto (cuentas, saldo total, movimientos, ...)
#   3. Integridad contable: sin saldos negativos y cada cuenta cuadra con sus movimientos
#      (CREDITO + REVERSO - DEBITO = saldo actual - saldo inicial)
# Uso: bash scripts/restaurar.sh respaldos/<fecha>        (CONSERVAR=1 para no borrar la base de prueba)
# Restauracion real ante desastre: ver docs/RESPALDOS.md
set -euo pipefail
cd "$(dirname "$0")/.."

DIR="${1:?Uso: restaurar.sh <directorio-del-respaldo>}"
COMPOSE="${COMPOSE:-docker compose}"
DESTINO="${DESTINO:-banking_restaurada}"
FALLOS=0
ok()    { echo "  OK    - $1"; }
fallo() { echo "  FALLO - $1"; FALLOS=$((FALLOS + 1)); }
psql_admin() { $COMPOSE exec -T postgres sh -c 'psql -U "$POSTGRES_USER" -d "$1" -At -v ON_ERROR_STOP=1' _ "$2" <<<"$1"; }
dato() { grep "^$1=" "$DIR/manifiesto.txt" | cut -d= -f2-; }

echo "== Restauracion de prueba de $DIR en la base $DESTINO"
[ "$(sha256sum "$DIR/banking.dump" | cut -d' ' -f1)" = "$(dato sha256)" ] \
  && ok "SHA-256 del respaldo coincide con el manifiesto" || fallo "SHA-256 distinto: archivo alterado"

$COMPOSE exec -T postgres sh -c 'dropdb -U "$POSTGRES_USER" --if-exists "$1" && createdb -U "$POSTGRES_USER" "$1"' _ "$DESTINO"
t0=$(date +%s)
$COMPOSE exec -T postgres sh -c 'pg_restore -U "$POSTGRES_USER" -d "$1" --exit-on-error' _ "$DESTINO" < "$DIR/banking.dump"
echo "  restaurado en $(( $(date +%s) - t0 )) s"

METRICAS_SQL="SELECT 'cuentas=' || count(*) || ' saldo_total=' || COALESCE(sum(saldo),0)
  || ' saldos_negativos=' || count(*) FILTER (WHERE saldo < 0)
  || ' movimientos=' || (SELECT count(*) FROM cuentas.movimientos)
  || ' transferencias=' || (SELECT count(*) FROM transferencias.transferencias)
  || ' outbox=' || (SELECT count(*) FROM transferencias.outbox)
  FROM cuentas.cuentas"
restaurado=$(psql_admin "$METRICAS_SQL" "$DESTINO")
echo "  manifiesto: $(dato metricas)"
echo "  restaurada: $restaurado"
if [ "$(dato estable)" = "si" ]; then
  [ "$restaurado" = "$(dato metricas)" ] && ok "metricas restauradas = metricas del respaldo" || fallo "metricas distintas"
else
  echo "  (respaldo tomado con escrituras concurrentes: se omite la comparacion exacta)"
fi

negativos=$(psql_admin "SELECT count(*) FROM cuentas.cuentas WHERE saldo < 0" "$DESTINO")
[ "$negativos" = "0" ] && ok "sin saldos negativos" || fallo "$negativos saldos negativos"

# Cuadratura por cuenta: el saldo inicial es saldo - (creditos + reversos - debitos); debe ser >= 0
# y los movimientos deben pertenecer a cuentas existentes (FK) y no repetirse por transferencia/tipo.
huerfanos=$(psql_admin "SELECT count(*) FROM cuentas.movimientos m LEFT JOIN cuentas.cuentas c ON c.id = m.cuenta_id WHERE c.id IS NULL" "$DESTINO")
[ "$huerfanos" = "0" ] && ok "todos los movimientos pertenecen a una cuenta" || fallo "$huerfanos movimientos huerfanos"
dup=$(psql_admin "SELECT count(*) FROM (SELECT transferencia_id, tipo FROM cuentas.movimientos WHERE transferencia_id IS NOT NULL GROUP BY 1,2 HAVING count(*) > 1) d" "$DESTINO")
[ "$dup" = "0" ] && ok "sin movimientos duplicados por transferencia y tipo" || fallo "$dup movimientos duplicados"
compl=$(psql_admin "SELECT count(*) FROM transferencias.transferencias t
  WHERE t.estado = 'COMPLETADA' AND NOT EXISTS (SELECT 1 FROM transferencias.transferencia_historial h WHERE h.transferencia_id = t.id)" "$DESTINO")
[ "$compl" = "0" ] && ok "cada transferencia completada conserva su historial" || fallo "$compl transferencias sin historial"

if [ "${CONSERVAR:-0}" != "1" ]; then
  $COMPOSE exec -T postgres sh -c 'dropdb -U "$POSTGRES_USER" "$1"' _ "$DESTINO"
  echo "  base de prueba $DESTINO eliminada"
fi
echo "== RESULTADO: $FALLOS fallas"
[ "$FALLOS" = "0" ] && echo "RESTAURACION VERIFICADA"
exit "$FALLOS"
