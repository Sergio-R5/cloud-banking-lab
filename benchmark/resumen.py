#!/usr/bin/env python3
"""Genera la tabla comparativa Markdown a partir de los JSON de benchmark/run.sh."""
import json
import sys

java, py = (json.load(open(p, encoding="utf-8")) for p in sys.argv[1:3])
cpus = sys.argv[3] if len(sys.argv) > 3 else "1"
print("## Benchmark Java/Spring Boot vs Python/FastAPI\n")
print(f"Mismo PostgreSQL 16, mismos limites por contenedor ({cpus} vCPU, 768 MB), misma carga y 32 clientes concurrentes.\n")
print("| Escenario | Metrica | Java / Spring Boot | Python / FastAPI |")
print("|---|---|---|---|")
for ej, ep in zip(java["escenarios"], py["escenarios"]):
    n = ej["escenario"]
    print(f"| {n} ({ej['solicitudes']} sol.) | solicitudes/s | **{ej['solicitudes_por_s']}** | **{ep['solicitudes_por_s']}** |")
    for k in ("p50", "p95", "p99"):
        print(f"| {n} | latencia {k} (ms) | {ej['latencia_ms'][k]} | {ep['latencia_ms'][k]} |")
rj, rp = java["recursos"], py["recursos"]
etiquetas = {"arranque_s": "Tiempo de arranque (s)", "memoria_reposo_mib": "Memoria en reposo (MiB)",
             "memoria_max_carga_mib": "Memoria maxima bajo carga (MiB)", "cpu_max_pct": "CPU maxima (%)",
             "imagen_mb": "Tamano de imagen (MB)"}
for k, t in etiquetas.items():
    print(f"| recursos | {t} | {rj[k]} | {rp[k]} |")
print(f"| correccion | verificaciones OK | {java['verificaciones_ok']} (fallidas: {len(java['verificaciones_fallidas'])}) "
      f"| {py['verificaciones_ok']} (fallidas: {len(py['verificaciones_fallidas'])}) |")
