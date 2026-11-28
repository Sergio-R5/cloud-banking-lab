#!/bin/bash
# Se ejecuta una sola vez al crear la base de datos (contenedor postgres o EC2).
# Crea un usuario y un esquema por microservicio: cada servicio es dueno de SUS tablas
# y no tiene permisos sobre las del otro (persistencia separada).
set -euo pipefail

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<-EOSQL
    CREATE USER cuentas_app WITH PASSWORD '${CUENTAS_DB_PASSWORD}';
    CREATE USER transferencias_app WITH PASSWORD '${TRANSFERENCIAS_DB_PASSWORD}';

    CREATE SCHEMA cuentas AUTHORIZATION cuentas_app;
    CREATE SCHEMA transferencias AUTHORIZATION transferencias_app;

    REVOKE ALL ON DATABASE ${POSTGRES_DB} FROM PUBLIC;
    REVOKE ALL ON SCHEMA public FROM PUBLIC;
    GRANT CONNECT ON DATABASE ${POSTGRES_DB} TO cuentas_app, transferencias_app;
EOSQL

echo "Esquemas 'cuentas' y 'transferencias' creados con usuarios separados"
