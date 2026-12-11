#!/usr/bin/env bash
# Respaldo logico de la base banking (issue #21).
#  - pg_dump formato custom de los esquemas cuentas y transferencias en UNA sola instantanea
#    (consistente entre esquemas); pg_restore -n permite restaurar cada esquema por separado.
#  - Manifiesto con metricas de control (cuentas, suma de saldos, movimientos, transferencias,
#    outbox) y SHA-256 del archivo, para verificar la restauracion.
#  - Si se define S3_BUCKET, sube el respaldo cifrado (SSE AES256) a s3://$S3_BUCKET/respaldos/.
# Uso local:  bash scripts/respaldo.sh
# Uso en EC2: COMPOSE="docker compose -f docker-compose.yml -f docker-compose.aws.yml" S3_BUCKET=<bucket> bash scripts/respaldo.sh
# Salida: respaldos/<fecha>/banking.dump, manifiesto.txt (ruta en la ultima linea)
set -euo pipefail
cd "$(dirname "$0")/.."

COMPOSE="${COMPOSE:-docker compose}"
FECHA=$(date -u +%Y%m%d-%H%M%S)
DIR="${DIR_RESPALDOS:-respaldos}/$FECHA"
mkdir -p "$DIR"
umask 077

psql_admin() {  # ejecuta SQL como el usuario administrador dentro del contenedor
  $COMPOSE exec -T postgres sh -c 'psql -U "$POSTGRES_USER" -d "${1:-banking}" -At -v ON_ERROR_STOP=1' _ "${2:-banking}" <<<"$1"
}

METRICAS_SQL="SELECT 'cuentas=' || count(*) || ' saldo_total=' || COALESCE(sum(saldo),0)
  || ' saldos_negativos=' || count(*) FILTER (WHERE saldo < 0)
  || ' movimientos=' || (SELECT count(*) FROM cuentas.movimientos)
  || ' transferencias=' || (SELECT count(*) FROM transferencias.transferencias)
  || ' outbox=' || (SELECT count(*) FROM transferencias.outbox)
  FROM cuentas.cuentas"

antes=$(psql_admin "$METRICAS_SQL")
$COMPOSE exec -T postgres sh -c 'pg_dump -U "$POSTGRES_USER" -d banking -Fc -n cuentas -n transferencias' > "$DIR/banking.dump"
despues=$(psql_admin "$METRICAS_SQL")

[ -s "$DIR/banking.dump" ] || { echo "ERROR: respaldo vacio"; exit 1; }
SHA=$(sha256sum "$DIR/banking.dump" | cut -d' ' -f1)
{
  echo "fecha_utc=$FECHA"
  echo "archivo=banking.dump"
  echo "bytes=$(wc -c < "$DIR/banking.dump")"
  echo "sha256=$SHA"
  echo "esquemas=cuentas,transferencias"
  echo "metricas=$antes"
  if [ "$antes" = "$despues" ]; then echo "estable=si"; else echo "estable=no (hubo escrituras durante el respaldo)"; fi
} > "$DIR/manifiesto.txt"
echo "Respaldo: $DIR/banking.dump ($(wc -c < "$DIR/banking.dump") bytes)"
echo "Metricas: $antes"

if [ -n "${S3_BUCKET:-}" ]; then
  aws s3 cp "$DIR/" "s3://$S3_BUCKET/respaldos/$FECHA/" --recursive --sse AES256 --only-show-errors
  echo "Subido a s3://<bucket>/respaldos/$FECHA/ (cifrado AES256)"
fi
# Retencion local: conservar los 7 respaldos mas recientes
ls -1dt "${DIR_RESPALDOS:-respaldos}"/*/ 2>/dev/null | tail -n +8 | xargs -r rm -rf
echo "$DIR"
