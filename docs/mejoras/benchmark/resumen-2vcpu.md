## Benchmark Java/Spring Boot vs Python/FastAPI

Mismo PostgreSQL 16, mismos limites por contenedor (2 vCPU, 768 MB), misma carga y 32 clientes concurrentes.

| Escenario | Metrica | Java / Spring Boot | Python / FastAPI |
|---|---|---|---|
| lecturas_saldo (10000 sol.) | solicitudes/s | **2909.6** | **2995.1** |
| lecturas_saldo | latencia p50 (ms) | 8.5 | 8.6 |
| lecturas_saldo | latencia p95 (ms) | 28.0 | 24.2 |
| lecturas_saldo | latencia p99 (ms) | 43.4 | 32.8 |
| debitos_concurrentes (10000 sol.) | solicitudes/s | **810.1** | **1070.8** |
| debitos_concurrentes | latencia p50 (ms) | 18.9 | 21.3 |
| debitos_concurrentes | latencia p95 (ms) | 163.6 | 90.2 |
| debitos_concurrentes | latencia p99 (ms) | 295.7 | 130.1 |
| cuenta_caliente (2000 sol.) | solicitudes/s | **604.2** | **739.3** |
| cuenta_caliente | latencia p50 (ms) | 23.5 | 25.5 |
| cuenta_caliente | latencia p95 (ms) | 212.0 | 175.9 |
| cuenta_caliente | latencia p99 (ms) | 367.0 | 273.0 |
| debitos_duplicados (500 sol.) | solicitudes/s | **863.3** | **1048.1** |
| debitos_duplicados | latencia p50 (ms) | 20.7 | 27.7 |
| debitos_duplicados | latencia p95 (ms) | 120.3 | 47.7 |
| debitos_duplicados | latencia p99 (ms) | 164.7 | 52.6 |
| recursos | Tiempo de arranque (s) | 4.56 | 1.54 |
| recursos | Memoria en reposo (MiB) | 157.5 | 174.5 |
| recursos | Memoria maxima bajo carga (MiB) | 206.8 | 181.5 |
| recursos | CPU maxima (%) | 202.13 | 201.97 |
| recursos | Tamano de imagen (MB) | 140.3 | 64.0 |
| correccion | verificaciones OK | 4 (fallidas: 0) | 4 (fallidas: 0) |
