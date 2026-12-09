#!/usr/bin/env python3
"""
Carga identica contra una implementacion de cuentas (Java o Python) y verificacion de su correccion.
Uso: python3 benchmark/comparar.py --nombre java --base http://localhost:8081 --salida resultados/java.json
Escenarios: lecturas de saldo, debitos concurrentes, cuenta caliente y debitos duplicados (idempotencia).
"""
import argparse
import importlib.util
import json
import os
import random
import sys
import time
import uuid

_spec = importlib.util.spec_from_file_location("carga", os.path.join(os.path.dirname(__file__), "..", "scripts", "carga.py"))
carga = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(carga)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--nombre", required=True)
    ap.add_argument("--base", required=True)
    ap.add_argument("--operaciones", type=int, default=5000)
    ap.add_argument("--caliente", type=int, default=2000)
    ap.add_argument("--duplicados", type=int, default=500)
    ap.add_argument("--hilos", type=int, default=32)
    ap.add_argument("--salida", required=True)
    a = ap.parse_args()
    base = a.base.rstrip("/")
    C = lambda: carga.cliente(base)
    rnd = random.Random(7)
    v = carga.Verificador()
    out = {"implementacion": a.nombre, "parametros": vars(a), "escenarios": []}

    print(f"== [{a.nombre}] preparando 100 cuentas")
    ids = []
    for i in range(100):
        st, js, _, _ = C().req("POST", "/cuentas", {"titular": f"Bench {a.nombre} {i}", "saldoInicial": 1000000})
        ids.append(js["id"])
    # calentamiento (JIT en Java / caches en ambos): no se mide
    for i in range(500):
        C().req("GET", f"/cuentas/{ids[i % 100]}/saldo")

    tareas = [lambda i=i: C().req("GET", f"/cuentas/{ids[i % 100]}/saldo") for i in range(a.operaciones)]
    _, m = carga.ejecutar(f"{a.nombre}: lecturas", tareas, a.hilos)
    out["escenarios"].append({**m, "escenario": "lecturas_saldo"})
    v.check(m["codigos_http"].get("200") == a.operaciones, "todas las lecturas 200")

    def debito(cuenta, tx=None, monto=1):
        return lambda: C().req("POST", f"/cuentas/{cuenta}/debitos",
                               {"transferenciaId": str(tx or uuid.uuid4()), "monto": monto})
    tareas = [debito(rnd.choice(ids)) for _ in range(a.operaciones)]
    _, m = carga.ejecutar(f"{a.nombre}: debitos", tareas, a.hilos)
    out["escenarios"].append({**m, "escenario": "debitos_concurrentes"})
    v.check(m["codigos_http"].get("201") == a.operaciones, "todos los debitos 201")

    _, hot, _, _ = C().req("POST", "/cuentas", {"titular": f"Bench {a.nombre} caliente", "saldoInicial": a.caliente // 2})
    tareas = [debito(hot["id"]) for _ in range(a.caliente)]
    res, m = carga.ejecutar(f"{a.nombre}: cuenta caliente", tareas, a.hilos)
    s = float(C().req("GET", f"/cuentas/{hot['id']}/saldo")[1]["saldo"])
    out["escenarios"].append({**m, "escenario": "cuenta_caliente", "saldo_final": s})
    v.check(m["codigos_http"].get("201") == a.caliente // 2 and s == 0, f"cuenta caliente: {a.caliente // 2} debitos y saldo final 0 ({s})")

    _, dup, _, _ = C().req("POST", "/cuentas", {"titular": f"Bench {a.nombre} dup", "saldoInicial": 1000})
    tx = uuid.uuid4()
    tareas = [debito(dup["id"], tx, 100) for _ in range(a.duplicados)]
    res, m = carga.ejecutar(f"{a.nombre}: duplicados", tareas, a.hilos)
    s = float(C().req("GET", f"/cuentas/{dup['id']}/saldo")[1]["saldo"])
    out["escenarios"].append({**m, "escenario": "debitos_duplicados", "saldo_final": s})
    v.check(m["codigos_http"].get("201") == 1 and s == 900, f"duplicados: 1 debito real y saldo 900 ({s})")

    out["verificaciones_ok"], out["verificaciones_fallidas"] = len(v.ok), v.fallos
    os.makedirs(os.path.dirname(a.salida) or ".", exist_ok=True)
    with open(a.salida, "w", encoding="utf-8") as f:
        json.dump(out, f, ensure_ascii=False, indent=2)
    sys.exit(1 if v.fallos else 0)


if __name__ == "__main__":
    main()
