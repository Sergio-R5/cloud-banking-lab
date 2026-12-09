## Benchmark Java/Spring Boot vs Python/FastAPI

Mismo PostgreSQL 16, mismos limites por contenedor (1 vCPU, 768 MB), misma carga y 32 clientes concurrentes.

| Escenario | Metrica | Java / Spring Boot | Python / FastAPI |
|---|---|---|---|
| lecturas_saldo (10000 sol.) | solicitudes/s | **1417.7** | **1136.4** |
| lecturas_saldo | latencia p50 (ms) | 9.0 | 14.3 |
| lecturas_saldo | latencia p95 (ms) | 76.3 | 69.3 |
| lecturas_saldo | latencia p99 (ms) | 90.0 | 72.0 |
| debitos_concurrentes (10000 sol.) | solicitudes/s | **744.9** | **638.6** |
| debitos_concurrentes | latencia p50 (ms) | 26.6 | 44.3 |
| debitos_concurrentes | latencia p95 (ms) | 100.0 | 79.8 |
| debitos_concurrentes | latencia p99 (ms) | 161.5 | 91.4 |
| cuenta_caliente (2000 sol.) | solicitudes/s | **643.2** | **833.1** |
| cuenta_caliente | latencia p50 (ms) | 39.0 | 36.6 |
| cuenta_caliente | latencia p95 (ms) | 102.3 | 59.4 |
| cuenta_caliente | latencia p99 (ms) | 128.1 | 68.8 |
| debitos_duplicados (500 sol.) | solicitudes/s | **693.1** | **782.7** |
| debitos_duplicados | latencia p50 (ms) | 37.2 | 34.1 |
| debitos_duplicados | latencia p95 (ms) | 97.5 | 66.9 |
| debitos_duplicados | latencia p99 (ms) | 125.0 | 70.0 |
| recursos | Tiempo de arranque (s) | 7.44 | 1.23 |
| recursos | Memoria en reposo (MiB) | 145.8 | 101.0 |
| recursos | Memoria maxima bajo carga (MiB) | 208.0 | 106.0 |
| recursos | CPU maxima (%) | 103.75 | 105.75 |
| recursos | Tamano de imagen (MB) | 140.3 | 64.0 |
| correccion | verificaciones OK | 4 (fallidas: 0) | 4 (fallidas: 0) |
