"""
Prototipo EQUIVALENTE de cuentas-service en Python + FastAPI, solo para el benchmark (issue #33).
Implementa las mismas operaciones criticas y la MISMA logica de integridad que la version Java:
  POST /cuentas, GET /cuentas/{id}/saldo, POST /cuentas/{id}/debitos (idempotente por transferenciaId)
  - pg_advisory_xact_lock por transferencia + SELECT ... FOR UPDATE de la cuenta
  - UNIQUE (transferencia_id, tipo) y CHECK saldo >= 0
No es parte de la solucion entregada: existe para comparar con evidencia.
"""
import os
import uuid
from contextlib import asynccontextmanager
from decimal import Decimal

from fastapi import FastAPI
from fastapi.encoders import jsonable_encoder
from fastapi.responses import JSONResponse
from psycopg.rows import dict_row
from psycopg_pool import ConnectionPool
from pydantic import BaseModel, Field

pool = ConnectionPool(os.environ["DATABASE_URL"], min_size=1, max_size=int(os.getenv("POOL_SIZE", "5")),
                      kwargs={"row_factory": dict_row}, open=False)

DDL = [
    "CREATE SCHEMA IF NOT EXISTS py",
    """CREATE TABLE IF NOT EXISTS py.cuentas (
         id BIGSERIAL PRIMARY KEY, titular VARCHAR(80) NOT NULL,
         saldo NUMERIC(15,2) NOT NULL CHECK (saldo >= 0),
         estado VARCHAR(20) NOT NULL DEFAULT 'ACTIVA', creada_en TIMESTAMPTZ NOT NULL DEFAULT now())""",
    """CREATE TABLE IF NOT EXISTS py.movimientos (
         id BIGSERIAL PRIMARY KEY, cuenta_id BIGINT NOT NULL REFERENCES py.cuentas(id),
         transferencia_id UUID NOT NULL, tipo VARCHAR(10) NOT NULL, monto NUMERIC(15,2) NOT NULL CHECK (monto > 0),
         saldo_resultante NUMERIC(15,2) NOT NULL, creado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
         UNIQUE (transferencia_id, tipo))""",
]


@asynccontextmanager
async def ciclo(_app):
    pool.open(wait=True)
    with pool.connection() as c:
        c.execute("SELECT pg_advisory_lock(424242)")      # evita que dos workers creen tablas a la vez
        for sentencia in DDL:
            c.execute(sentencia)
        c.execute("SELECT pg_advisory_unlock(424242)")
    yield
    pool.close()


app = FastAPI(lifespan=ciclo)


class CrearCuenta(BaseModel):
    titular: str = Field(min_length=1, max_length=80)
    saldoInicial: Decimal = Field(ge=0)


class Operacion(BaseModel):
    transferenciaId: uuid.UUID
    monto: Decimal = Field(gt=0)


def error(status, codigo, mensaje):
    return JSONResponse(status_code=status, content={"error": codigo, "mensaje": mensaje})


@app.get("/health")
def health():
    return {"status": "UP"}


@app.post("/cuentas", status_code=201)
def crear(req: CrearCuenta):
    with pool.connection() as c:
        return c.execute("INSERT INTO py.cuentas (titular, saldo) VALUES (%s, %s) RETURNING id, titular, saldo, estado",
                         (req.titular, req.saldoInicial)).fetchone()


@app.get("/cuentas/{cuenta_id}/saldo")
def saldo(cuenta_id: int):
    with pool.connection() as c:
        r = c.execute("SELECT id, saldo, estado FROM py.cuentas WHERE id = %s", (cuenta_id,)).fetchone()
    if r is None:
        return error(404, "CUENTA_NO_EXISTE", f"No existe la cuenta {cuenta_id}")
    return {"cuentaId": r["id"], "saldo": r["saldo"], "moneda": "CLP", "estado": r["estado"]}


@app.post("/cuentas/{cuenta_id}/debitos")
def debitar(cuenta_id: int, op: Operacion):
    with pool.connection() as c:
        with c.transaction():
            c.execute("SELECT pg_advisory_xact_lock(hashtextextended(%s, 0))", (str(op.transferenciaId),))
            cuenta = c.execute("SELECT * FROM py.cuentas WHERE id = %s FOR UPDATE", (cuenta_id,)).fetchone()
            if cuenta is None:
                return error(404, "CUENTA_NO_EXISTE", f"No existe la cuenta {cuenta_id}")
            previo = c.execute("SELECT * FROM py.movimientos WHERE transferencia_id = %s AND tipo = 'DEBITO'",
                               (op.transferenciaId,)).fetchone()
            if previo is not None:
                return JSONResponse(status_code=200, content=jsonable_encoder({**previo, "idempotente": True}))
            if cuenta["saldo"] < op.monto:
                return error(422, "FONDOS_INSUFICIENTES", f"Saldo insuficiente en la cuenta {cuenta_id}")
            nuevo = cuenta["saldo"] - op.monto
            c.execute("UPDATE py.cuentas SET saldo = %s WHERE id = %s", (nuevo, cuenta_id))
            mov = c.execute("INSERT INTO py.movimientos (cuenta_id, transferencia_id, tipo, monto, saldo_resultante) "
                            "VALUES (%s, %s, 'DEBITO', %s, %s) RETURNING *",
                            (cuenta_id, op.transferenciaId, op.monto, nuevo)).fetchone()
    return JSONResponse(status_code=201, content=jsonable_encoder({**mov, "idempotente": False}))
