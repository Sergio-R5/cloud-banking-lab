#!/usr/bin/env bash
# Benchmark reproducible Java/Spring Boot vs Python/FastAPI (issue #33).
# Ambas implementaciones corren con los MISMOS limites (1 CPU, 768 MB) contra el MISMO PostgreSQL
# y reciben la MISMA carga. Requiere Docker y Python 3. Uso: bash benchmark/run.sh
set -euo pipefail
cd "$(dirname "$0")/.."
OUT=benchmark/resultados
mkdir -p "$OUT"
CPUS=${CPUS:-1}
OPS=${OPS:-5000}
LIM=(--cpus "$CPUS" --memory 768m)
# Mismo total de conexiones a la BD: Java (Hikari) = Python (workers x pool)
POOL_TOTAL=$(( CPUS * 6 ))
WORKERS=$(( CPUS * 2 ))
PW=bench-$(date +%s)

docker network create bench >/dev/null 2>&1 || true
docker rm -f pg java py >/dev/null 2>&1 || true
docker run -d --name pg --network bench -e POSTGRES_DB=banking -e POSTGRES_USER=admin -e POSTGRES_PASSWORD="$PW" \
  -e CUENTAS_DB_PASSWORD="$PW" -e TRANSFERENCIAS_DB_PASSWORD="$PW" \
  -v "$PWD/db/init:/docker-entrypoint-initdb.d:ro" postgres:16-alpine >/dev/null
until docker exec pg pg_isready -U admin -d banking >/dev/null 2>&1; do sleep 1; done
sleep 3

echo "== Construyendo imagenes"
docker build -q --build-arg MODULO=cuentas-service -t bench-java . >/dev/null
docker build -q -t bench-python benchmark/python-cuentas >/dev/null

medir() {  # medir NOMBRE PUERTO URL_SALUD -- docker run args...
  local nombre=$1 puerto=$2 salud=$3; shift 4
  local t0 t1
  t0=$(date +%s.%N)
  docker run -d --name "$nombre" --network bench "${LIM[@]}" -p "$puerto:$puerto" "$@" >/dev/null
  until [ "$(curl -s -o /dev/null -w '%{http_code}' "http://localhost:$puerto$salud")" = "200" ]; do sleep 0.2; done
  t1=$(date +%s.%N)
  local arranque mem_reposo
  arranque=$(echo "$t1 - $t0" | bc)
  sleep 5
  mem_reposo=$(docker stats --no-stream --format '{{.MemUsage}}' "$nombre" | cut -d/ -f1)
  # muestreo de memoria y CPU durante la carga
  ( while docker inspect "$nombre" >/dev/null 2>&1; do docker stats --no-stream --format '{{.MemUsage}}|{{.CPUPerc}}' "$nombre"; sleep 1; done ) > "$OUT/$nombre-stats.txt" 2>/dev/null &
  local muestreo=$!
  python3 benchmark/comparar.py --nombre "$nombre" --base "http://localhost:$puerto" --operaciones "$OPS" --salida "$OUT/$nombre.json" || echo "FALLARON VERIFICACIONES en $nombre"
  kill $muestreo 2>/dev/null || true
  local imagen
  imagen=$(docker image inspect -f '{{.Size}}' "bench-$( [ "$nombre" = java ] && echo java || echo python)")
  python3 - "$OUT/$nombre.json" "$OUT/$nombre-stats.txt" "$arranque" "$mem_reposo" "$imagen" <<'PY'
import json, re, sys
ruta, stats, arranque, mem, imagen = sys.argv[1:]
def mib(t):
    n, u = re.match(r"\s*([\d.]+)\s*([KMG]i?B)", t).groups()
    return round(float(n) * {"KiB": 1/1024, "MiB": 1, "GiB": 1024, "kB": 1/1000, "MB": 1, "GB": 1000}[u], 1)
mem_max, cpu_max = 0, 0
for linea in open(stats):
    if "|" in linea:
        m, c = linea.strip().split("|")
        mem_max = max(mem_max, mib(m)); cpu_max = max(cpu_max, float(c.strip("%")))
d = json.load(open(ruta))
d["recursos"] = {"arranque_s": round(float(arranque), 2), "memoria_reposo_mib": mib(mem),
                 "memoria_max_carga_mib": mem_max, "cpu_max_pct": cpu_max, "imagen_mb": round(int(imagen) / 1e6, 1)}
json.dump(d, open(ruta, "w"), ensure_ascii=False, indent=2)
print(f"  recursos {d['implementacion']}: {d['recursos']}")
PY
  docker rm -f "$nombre" >/dev/null
}

echo "== Java / Spring Boot (cuentas-service real)"
medir java 8081 /actuator/health -- -e DB_URL=jdbc:postgresql://pg:5432/banking -e DB_USER=cuentas_app \
  -e DB_PASSWORD="$PW" -e SQS_HABILITADO=false -e SPRING_DATASOURCE_HIKARI_MAXIMUMPOOLSIZE="$POOL_TOTAL" bench-java
echo "== Python / FastAPI (prototipo equivalente)"
medir py 8000 /health -- -e DATABASE_URL="postgresql://admin:$PW@pg:5432/banking" -e POOL_SIZE=3 -e WORKERS="$WORKERS" bench-python

python3 benchmark/resumen.py "$OUT/java.json" "$OUT/py.json" "$CPUS" | tee "$OUT/RESUMEN.md"
docker rm -f pg >/dev/null; docker network rm bench >/dev/null
