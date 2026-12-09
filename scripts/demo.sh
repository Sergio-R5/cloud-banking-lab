#!/usr/bin/env bash
# =============================================================================
# Cloud Banking Lab - Demostracion y prueba end-to-end
# Genera TODAS las evidencias minimas de la pauta:
#   saldos antes/despues, rechazo por fondos insuficientes, duplicado idempotente,
#   falla de servicio y compensacion/recuperacion, Circuit Breaker abierto/cerrado,
#   evento en cola (SQS) con duplicado ignorado, y logs con correlation id.
#
# Uso:   ./scripts/demo.sh                 (contra http://localhost:8080)
#        BASE_URL=https://<ip-ec2-con-guiones>.sslip.io ./scripts/demo.sh   (AWS, HTTPS 443)
# Requiere: bash y curl. Lee ADMIN_TOKEN desde el entorno o desde el archivo .env
# La salida queda tambien en evidencias/demo-<fecha>.log
# =============================================================================
set -uo pipefail

BASE="${BASE_URL:-http://localhost:8080}"
if [ -z "${ADMIN_TOKEN:-}" ] && [ -f .env ]; then
  ADMIN_TOKEN=$(grep '^ADMIN_TOKEN=' .env | cut -d= -f2- | tr -d '\r')
fi
ADMIN_TOKEN="${ADMIN_TOKEN:-}"
ADMIN="X-Admin-Token: ${ADMIN_TOKEN}"

mkdir -p evidencias
LOG="evidencias/demo-$(date +%Y%m%d-%H%M%S).log"
exec > >(tee -a "$LOG") 2>&1

TMP_BODY=$(mktemp)
TMP_HDRS=$(mktemp)
trap 'rm -f "$TMP_BODY" "$TMP_HDRS"' EXIT
FALLOS=0
CODE=""
BODY=""

titulo() {
  echo
  echo "=============================================================================="
  echo "== $*"
  echo "=============================================================================="
}

# req METODO RUTA DATOS [HEADER...]   (DATOS puede ser "")
req() {
  local metodo="$1" ruta="$2" datos="$3"
  shift 3
  local args=(-s -o "$TMP_BODY" -D "$TMP_HDRS" -w '%{http_code}' -X "$metodo" "$BASE$ruta"
              -H 'Content-Type: application/json' -H "X-Correlation-Id: demo-$(date +%s)-$RANDOM")
  local h
  for h in "$@"; do args+=(-H "$h"); done
  if [ -n "$datos" ]; then args+=(-d "$datos"); fi
  CODE=$(curl "${args[@]}") || CODE="000"
  BODY=$(cat "$TMP_BODY")
  echo "> $metodo $ruta $datos"
  echo "< HTTP $CODE $BODY"
}

# Extrae el primer valor de un campo de un JSON plano: campo estado
campo() {
  echo "$BODY" | grep -o "\"$1\":\"\{0,1\}[^,\"}]*" | head -1 | sed -E "s/\"$1\":\"?//"
}

header() {
  grep -i "^$1:" "$TMP_HDRS" | head -1 | cut -d: -f2- | tr -d ' \r'
}

ok()    { echo "   OK  - $*"; }
fallo() { echo "   FALLO - $*"; FALLOS=$((FALLOS + 1)); }

esperar_http() {
  if [ "$CODE" = "$1" ]; then ok "HTTP $1"; else fallo "se esperaba HTTP $1 y llego $CODE"; fi
}

esperar_campo() {
  local v
  v=$(campo "$1")
  if [ "$v" = "$2" ]; then ok "$1 = $2"; else fallo "se esperaba $1 = $2 y llego '$v'"; fi
}

saldo() {
  curl -s "$BASE/cuentas/$1/saldo" | grep -o '"saldo":[0-9.]*' | cut -d: -f2
}

esperar_saldo() {
  local actual
  actual=$(saldo "$1")
  if awk -v a="$actual" -v b="$2" 'BEGIN { exit !(a + 0 == b + 0) }'; then
    ok "saldo cuenta $1 = $actual"
  else
    fallo "saldo cuenta $1: esperado $2, actual $actual"
  fi
}

clave() { echo "demo-$(date +%s%N)-$RANDOM"; }

transferir() {  # transferir ORIGEN DESTINO MONTO [KEY]
  local key="${4:-$(clave)}"
  ULTIMA_KEY="$key"
  req POST /transferencias "{\"cuentaOrigen\":$1,\"cuentaDestino\":$2,\"monto\":$3}" "Idempotency-Key: $key"
  ULTIMA_TX=$(campo id)
}

estado_cb() {
  curl -s -H "$ADMIN" "$BASE/admin/circuit-breakers" | grep -o '"nombre":"cuentasCreditos","estado":"[A-Z_]*"' | sed -E 's/.*"estado":"//; s/"//'
}

# -----------------------------------------------------------------------------
titulo "0. Esperando que el sistema este listo en $BASE"
for i in $(seq 1 90); do
  c1=$(curl -s -o /dev/null -w '%{http_code}' "$BASE/cuentas/999999999" || true)
  c2=$(curl -s -o /dev/null -w '%{http_code}' "$BASE/transferencias?limite=1" || true)
  if [ "$c1" = "404" ] && [ "$c2" = "200" ]; then ok "gateway, cuentas-service y transferencias-service responden"; break; fi
  if [ "$i" = "90" ]; then fallo "el sistema no respondio a tiempo"; exit 1; fi
  sleep 2
done
req POST /admin/fallas '{"modo":"NINGUNA"}' "$ADMIN"
req POST /admin/circuit-breakers/cuentasCreditos/reset "" "$ADMIN"

titulo "1. Crear cuentas de prueba (titulares y montos ficticios)"
req POST /cuentas '{"titular":"Cuenta Demo A","saldoInicial":100000}'; esperar_http 201; A=$(campo id)
req POST /cuentas '{"titular":"Cuenta Demo B","saldoInicial":5000}';   esperar_http 201; B=$(campo id)
req POST /cuentas '{"titular":"Cuenta Demo C","saldoInicial":0}';      esperar_http 201; C=$(campo id)
echo "   Cuentas creadas: A=$A B=$B C=$C"

titulo "2. Saldos ANTES"
req GET "/cuentas/$A/saldo" ""
req GET "/cuentas/$B/saldo" ""

titulo "3. Validaciones (errores HTTP comprensibles)"
req POST /transferencias "{\"cuentaOrigen\":$A,\"cuentaDestino\":$B,\"monto\":-50}" "Idempotency-Key: $(clave)"
esperar_http 400
req POST /transferencias "{\"cuentaOrigen\":$A,\"cuentaDestino\":$A,\"monto\":10}" "Idempotency-Key: $(clave)"
esperar_http 400
req POST /transferencias "{\"cuentaOrigen\":$A,\"cuentaDestino\":$B,\"monto\":10}"
esperar_http 400; esperar_campo error IDEMPOTENCY_KEY_REQUERIDA
transferir "$A" 999999999 10
esperar_http 404; esperar_campo codigoMotivo CUENTA_NO_EXISTE

titulo "4. Transferencia EXITOSA: A -> B por 30.000"
transferir "$A" "$B" 30000
esperar_http 201; esperar_campo estado COMPLETADA
TX_OK="$ULTIMA_TX"; KEY_OK="$ULTIMA_KEY"
echo "   Saldos DESPUES:"
esperar_saldo "$A" 70000
esperar_saldo "$B" 35000

titulo "5. Transferencia RECHAZADA por fondos insuficientes: B -> A por 999.999"
transferir "$B" "$A" 999999
esperar_http 422; esperar_campo estado RECHAZADA; esperar_campo codigoMotivo FONDOS_INSUFICIENTES
esperar_saldo "$B" 35000

titulo "6. DUPLICADO idempotente: se reenvia la transferencia del paso 4 con la MISMA Idempotency-Key"
transferir "$A" "$B" 30000 "$KEY_OK"
esperar_http 201
if [ "$(header Idempotent-Replayed)" = "true" ] && [ "$(campo id)" = "$TX_OK" ]; then
  ok "misma transferencia $TX_OK devuelta (Idempotent-Replayed: true), sin mover dinero"
else
  fallo "la solicitud duplicada no fue idempotente"
fi
esperar_saldo "$A" 70000
echo "   Misma key con OTRO monto -> conflicto:"
transferir "$A" "$B" 1 "$KEY_OK"
esperar_http 409

titulo "7. Falla DEFINITIVA en el credito -> COMPENSACION (cuenta destino C bloqueada)"
req PUT "/cuentas/$C/estado" '{"estado":"BLOQUEADA"}'
transferir "$A" "$C" 1000
esperar_http 200; esperar_campo estado COMPENSADA; esperar_campo codigoMotivo CUENTA_BLOQUEADA
TX_COMP="$ULTIMA_TX"
esperar_saldo "$A" 70000
esperar_saldo "$C" 0
echo "   Historial de la Saga compensada:"
req GET "/transferencias/$TX_COMP/historial" ""
echo "   Movimientos de la cuenta A (DEBITO + REVERSO de la misma transferencia):"
req GET "/cuentas/$A/movimientos" ""
req PUT "/cuentas/$C/estado" '{"estado":"ACTIVA"}'

titulo "8. TIMEOUT AMBIGUO -> se VERIFICA antes de compensar (credito lento 4 s, timeout 2 s, 3 reintentos)"
req POST /admin/circuit-breakers/cuentasCreditos/reset "" "$ADMIN"
req POST /admin/fallas '{"modo":"LENTO","demoraMs":4000}' "$ADMIN"
transferir "$A" "$B" 2000
esperar_http 201; esperar_campo estado COMPLETADA; esperar_campo codigoMotivo CONFIRMADA_TRAS_VERIFICAR
req POST /admin/fallas '{"modo":"NINGUNA"}' "$ADMIN"
sleep 5   # deja terminar los reintentos lentos que siguen en curso (son idempotentes)
esperar_saldo "$A" 68000
esperar_saldo "$B" 37000

titulo "9. FALLA DE SERVICIO + CIRCUIT BREAKER (creditos responden 503)"
req POST /admin/circuit-breakers/cuentasCreditos/reset "" "$ADMIN"
req POST /admin/fallas '{"modo":"ERROR"}' "$ADMIN"
echo "   9a. Primera transferencia: 3 intentos fallidos (retry) -> verificacion -> compensacion"
transferir "$A" "$B" 100
esperar_campo estado COMPENSADA
echo "   9b. Segunda transferencia: el circuito se ABRE"
transferir "$A" "$B" 100
esperar_campo estado COMPENSADA
req GET /admin/circuit-breakers "" "$ADMIN"
if [ "$(estado_cb)" = "OPEN" ]; then ok "Circuit Breaker cuentasCreditos ABIERTO"; else fallo "el circuito deberia estar OPEN"; fi
echo "   9c. Con el circuito abierto la llamada falla RAPIDO (no espera timeouts) y se compensa"
INICIO=$(date +%s)
transferir "$A" "$B" 100
esperar_campo estado COMPENSADA
echo "   duracion: $(( $(date +%s) - INICIO )) s"
esperar_saldo "$A" 68000
echo "   9d. Se restablece el servicio y se espera la recuperacion del circuito (OPEN -> HALF_OPEN -> CLOSED)"
req POST /admin/fallas '{"modo":"NINGUNA"}' "$ADMIN"
sleep 17
echo "   estado del circuito tras la espera: $(estado_cb)"
transferir "$A" "$B" 500
esperar_http 201; esperar_campo estado COMPLETADA
transferir "$A" "$B" 500
esperar_http 201; esperar_campo estado COMPLETADA
if [ "$(estado_cb)" = "CLOSED" ]; then ok "Circuit Breaker CERRADO nuevamente"; else fallo "el circuito deberia estar CLOSED"; fi
esperar_saldo "$A" 67000
esperar_saldo "$B" 38000

titulo "10. MENSAJERIA: evento publicado via Outbox en SQS y consumido por cuentas-service"
sleep 6
req GET "/admin/outbox?transferenciaId=$TX_OK" "" "$ADMIN"
EVENT_ID=$(campo id)
req GET "/notificaciones?transferenciaId=$TX_OK" ""
if echo "$BODY" | grep -q "TransferenciaCompletada"; then ok "evento TransferenciaCompletada recibido desde la cola"; else fallo "no llego el evento a la cola"; fi
echo "   Se fuerza un REENVIO del mismo evento (simula entrega 'al menos una vez'):"
req POST "/admin/outbox/$EVENT_ID/republicar" "" "$ADMIN"
sleep 6
req GET "/notificaciones?transferenciaId=$TX_OK" ""
N=$(echo "$BODY" | grep -o '"event_id"' | wc -l | tr -d ' ')
if [ "$N" = "1" ]; then ok "el duplicado fue IGNORADO (sigue habiendo 1 notificacion)"; else fallo "hay $N notificaciones, se esperaba 1"; fi

titulo "11. SEGURIDAD del punto de entrada unico"
req POST "/cuentas/$A/debitos" "{\"transferenciaId\":\"$TX_OK\",\"monto\":1}"
esperar_http 403
req GET /admin/fallas ""
esperar_http 401

titulo "12. Historial y estado de una transferencia"
req GET "/transferencias/$TX_OK" ""
req GET "/transferencias/$TX_OK/historial" ""
req GET "/transferencias?cuentaId=$A&limite=20" ""

titulo "13. CONCURRENCIA: 100 transferencias SIMULTANEAS desde la MISMA cuenta (el saldo alcanza para 50)"
req POST /cuentas '{"titular":"Cuenta Demo X (concurrencia)","saldoInicial":5000}'; X=$(campo id)
req POST /cuentas '{"titular":"Cuenta Demo Y (concurrencia)","saldoInicial":0}'; Y=$(campo id)
RES_CONC=$(mktemp)
seq 1 100 | xargs -P 50 -I{} curl -s -o /dev/null -w '%{http_code}\n' -X POST "$BASE/transferencias" \
  -H 'Content-Type: application/json' -H "Idempotency-Key: conc-$X-{}" \
  -d "{\"cuentaOrigen\":$X,\"cuentaDestino\":$Y,\"monto\":100}" > "$RES_CONC"
COMPLETADAS=$(grep -c '^201$' "$RES_CONC"); RECHAZADAS=$(grep -c '^422$' "$RES_CONC")
echo "   100 usuarios a la vez sobre la cuenta $X: $COMPLETADAS completadas (201), $RECHAZADAS rechazadas por fondos insuficientes (422)"
if [ "$COMPLETADAS" = "50" ] && [ "$RECHAZADAS" = "50" ]; then ok "exactamente 50 completadas: ni una mas de lo que permite el saldo"; else fallo "se esperaban 50/50"; fi
esperar_saldo "$X" 0
esperar_saldo "$Y" 5000
echo "   (SELECT ... FOR UPDATE serializa los debitos sobre la misma fila; el CHECK saldo >= 0 es la ultima barrera)"
rm -f "$RES_CONC"

titulo "14. IDEMPOTENCIA: 30 solicitudes EN PARALELO con la MISMA Idempotency-Key"
req POST /cuentas '{"titular":"Cuenta Demo Z (idempotencia)","saldoInicial":1000}'; Z=$(campo id)
req POST /cuentas '{"titular":"Cuenta Demo W (idempotencia)","saldoInicial":0}'; W=$(campo id)
KEY_DUP="dup-$(clave)"
IDS_DUP=$(seq 1 30 | xargs -P 30 -I{} curl -s -w '\n' -X POST "$BASE/transferencias" \
  -H 'Content-Type: application/json' -H "Idempotency-Key: $KEY_DUP" \
  -d "{\"cuentaOrigen\":$Z,\"cuentaDestino\":$W,\"monto\":250}" | grep -o '"id":"[^"]*"' | sort | uniq -c)
echo "   ids devueltos (veces):"; echo "$IDS_DUP" | sed 's/^/     /'
if [ "$(echo "$IDS_DUP" | grep -c '"id"')" = "1" ]; then ok "las 30 respuestas apuntan a UNA sola transferencia"; else fallo "hubo mas de una transferencia"; fi
sleep 1
esperar_saldo "$Z" 750
esperar_saldo "$W" 250
req GET "/cuentas/$Z/movimientos" ""
N_DEB=$(echo "$BODY" | grep -o '"tipo":"DEBITO"' | wc -l | tr -d ' ')
if [ "$N_DEB" = "1" ]; then ok "un solo DEBITO registrado para 30 solicitudes"; else fallo "se registraron $N_DEB debitos"; fi

titulo "RESULTADO"
echo "Log guardado en $LOG"
echo "Para ver los logs de seguimiento:  docker compose logs transferencias cuentas | grep -E 'SAGA|OUTBOX|Evento|DUPLICADO'"
if [ "$FALLOS" -eq 0 ]; then
  echo "TODAS LAS VERIFICACIONES PASARON"
  exit 0
fi
echo "$FALLOS VERIFICACION(ES) FALLARON"
exit 1
