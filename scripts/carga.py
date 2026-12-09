#!/usr/bin/env python3
"""
Cloud Banking Lab - Prueba de carga e integridad con MILES de transacciones.

Escenarios (todos a traves del gateway, con datos ficticios):
  1. Carga general:     miles de transferencias concurrentes entre cientos de cuentas.
  2. Lecturas:          miles de consultas de saldo (latencia de lectura).
  3. Cuenta caliente:   miles de transferencias SIMULTANEAS desde la MISMA cuenta.
                        Deben completarse exactamente las que alcanza el saldo; nunca saldo negativo.
  4. Idempotencia:      cientos de solicitudes en paralelo con la MISMA Idempotency-Key -> 1 transferencia;
                        y N claves repetidas varias veces en paralelo -> N transferencias.
  5. Invariantes:       la suma de saldos de todas las cuentas creadas se conserva y ninguna queda negativa.

Solo usa la biblioteca estandar de Python 3.8+. Uso:
  python3 scripts/carga.py                                   # contra http://localhost:8080
  python3 scripts/carga.py --base http://<ec2> --transferencias 10000 --hilos 48
  python3 scripts/carga.py --comparar-directo http://cuentas:8081   # dentro de la red de Docker: costo del gateway
Resultado: evidencias/carga-<fecha>.json y un resumen en pantalla. Codigo de salida 1 si falla una verificacion.
"""
import argparse
import http.client
import json
import os
import random
import statistics
import sys
import threading
import time
import uuid
from concurrent.futures import ThreadPoolExecutor
from urllib.parse import urlparse

_local = threading.local()


class Cliente:
    """Conexion HTTP keep-alive por hilo (evita abrir un socket por solicitud)."""

    def __init__(self, base):
        u = urlparse(base)
        self.host, self.port = u.hostname, u.port or (443 if u.scheme == "https" else 80)
        self.https = u.scheme == "https"
        self.conn = None

    def _conectar(self):
        cls = http.client.HTTPSConnection if self.https else http.client.HTTPConnection
        self.conn = cls(self.host, self.port, timeout=60)

    def req(self, metodo, ruta, cuerpo=None, headers=None):
        h = {"Content-Type": "application/json"}
        if headers:
            h.update(headers)
        datos = json.dumps(cuerpo) if cuerpo is not None else None
        for intento in (1, 2):
            if self.conn is None:
                self._conectar()
            t0 = time.perf_counter()
            try:
                self.conn.request(metodo, ruta, body=datos, headers=h)
                r = self.conn.getresponse()
                crudo = r.read()
                ms = (time.perf_counter() - t0) * 1000
                try:
                    js = json.loads(crudo) if crudo else None
                except ValueError:
                    js = None
                return r.status, js, ms, {k.lower(): v for k, v in r.getheaders()}
            except (http.client.HTTPException, OSError):
                self.conn.close()
                self.conn = None
                if intento == 2:
                    return 0, None, (time.perf_counter() - t0) * 1000, {}


def cliente(base):
    clave = "c_" + base
    c = getattr(_local, clave, None)
    if c is None:
        c = Cliente(base)
        setattr(_local, clave, c)
    return c


def percentiles(lat):
    if not lat:
        return {}
    s = sorted(lat)
    p = lambda q: round(s[min(len(s) - 1, int(q * len(s)))], 1)
    return {"p50": p(0.50), "p90": p(0.90), "p95": p(0.95), "p99": p(0.99),
            "max": round(s[-1], 1), "promedio": round(statistics.mean(s), 1)}


def ejecutar(nombre, tareas, hilos):
    """Ejecuta tareas (funciones sin argumentos que devuelven (status, json, ms, headers)) en paralelo."""
    t0 = time.perf_counter()
    with ThreadPoolExecutor(max_workers=hilos) as ex:
        res = list(ex.map(lambda f: f(), tareas))
    dur = time.perf_counter() - t0
    codigos = {}
    for st, _, _, _ in res:
        codigos[str(st)] = codigos.get(str(st), 0) + 1
    m = {"escenario": nombre, "solicitudes": len(res), "hilos": hilos, "duracion_s": round(dur, 2),
         "solicitudes_por_s": round(len(res) / dur, 1) if dur else None,
         "latencia_ms": percentiles([r[2] for r in res]), "codigos_http": codigos}
    print(f"  {nombre}: {len(res)} solicitudes en {dur:.1f} s -> {m['solicitudes_por_s']} sol/s | "
          f"p50 {m['latencia_ms'].get('p50')} ms, p95 {m['latencia_ms'].get('p95')} ms, "
          f"p99 {m['latencia_ms'].get('p99')} ms | HTTP {codigos}")
    return res, m


class Verificador:
    def __init__(self):
        self.ok, self.fallos = [], []

    def check(self, cond, texto):
        (self.ok if cond else self.fallos).append(texto)
        print(f"   {'OK   ' if cond else 'FALLO'} - {texto}")


def main():
    ap = argparse.ArgumentParser(description="Prueba de carga e integridad - Cloud Banking Lab")
    ap.add_argument("--base", default=os.environ.get("BASE_URL", "http://localhost:8080"))
    ap.add_argument("--cuentas", type=int, default=200)
    ap.add_argument("--saldo-inicial", type=int, default=10000)
    ap.add_argument("--transferencias", type=int, default=5000)
    ap.add_argument("--lecturas", type=int, default=5000)
    ap.add_argument("--caliente", type=int, default=2000, help="transferencias simultaneas desde una misma cuenta")
    ap.add_argument("--duplicados", type=int, default=500, help="solicitudes paralelas con la misma Idempotency-Key")
    ap.add_argument("--claves", type=int, default=200, help="claves distintas repetidas --repeticiones veces")
    ap.add_argument("--repeticiones", type=int, default=5)
    ap.add_argument("--hilos", type=int, default=32)
    ap.add_argument("--comparar-directo", default=None, help="URL directa de cuentas-service para medir el costo del gateway")
    ap.add_argument("--salida", default="evidencias")
    a = ap.parse_args()

    rnd = random.Random(2026)
    v = Verificador()
    ejecucion = uuid.uuid4().hex[:8]
    resultado = {"fecha_utc": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()), "base": "<oculta>",
                 "parametros": {k: v_ for k, v_ in vars(a).items() if k not in ("base", "comparar_directo", "salida")},
                 "escenarios": []}
    base = a.base.rstrip("/")
    C = lambda: cliente(base)

    print(f"== Cloud Banking Lab: prueba de carga (ejecucion {ejecucion})")
    for i in range(60):
        st, _, _, _ = C().req("GET", "/transferencias?limite=1")
        if st == 200:
            break
        time.sleep(2)
    else:
        print("El sistema no responde"); sys.exit(1)

    # ---------------- Preparacion: cuentas ----------------
    print(f"== Creando {a.cuentas} cuentas ficticias con saldo {a.saldo_inicial}")
    tareas = [lambda i=i: C().req("POST", "/cuentas", {"titular": f"Carga {ejecucion} #{i}", "saldoInicial": a.saldo_inicial})
              for i in range(a.cuentas)]
    res, m = ejecutar("crear_cuentas", tareas, a.hilos)
    ids = [r[1]["id"] for r in res if r[0] == 201]
    v.check(len(ids) == a.cuentas, f"{a.cuentas} cuentas creadas")
    total_inicial = len(ids) * a.saldo_inicial

    # ---------------- 1. Carga general ----------------
    print(f"== 1. Carga general: {a.transferencias} transferencias concurrentes entre {len(ids)} cuentas")
    def transferir(o, d, monto, key=None):
        return lambda: C().req("POST", "/transferencias", {"cuentaOrigen": o, "cuentaDestino": d, "monto": monto},
                               {"Idempotency-Key": key or f"carga-{ejecucion}-{uuid.uuid4().hex}"})
    tareas = []
    for _ in range(a.transferencias):
        o, d = rnd.sample(ids, 2)
        tareas.append(transferir(o, d, rnd.randint(1, 500)))
    res, m = ejecutar("carga_general", tareas, a.hilos)
    estados, motivos = {}, {}
    for st, js, _, _ in res:
        e = (js or {}).get("estado", f"HTTP_{st}")
        estados[e] = estados.get(e, 0) + 1
        if e == "RECHAZADA":
            mo = (js or {}).get("codigoMotivo")
            motivos[mo] = motivos.get(mo, 0) + 1
    m["estados"], m["motivos_rechazo"] = estados, motivos
    resultado["escenarios"].append(m)
    print(f"   estados finales: {estados} | motivos de rechazo: {motivos}")
    v.check(set(estados) <= {"COMPLETADA", "RECHAZADA"} and m["codigos_http"].get("0", 0) == 0,
            "toda transferencia termino COMPLETADA o RECHAZADA (sin errores ni estados intermedios)")
    v.check(set(motivos) <= {"FONDOS_INSUFICIENTES"},
            "los unicos rechazos son de negocio (fondos insuficientes), ninguno por falla tecnica")

    # ---------------- 2. Lecturas ----------------
    print(f"== 2. Lecturas: {a.lecturas} consultas de saldo")
    tareas = [lambda i=i: C().req("GET", f"/cuentas/{ids[i % len(ids)]}/saldo") for i in range(a.lecturas)]
    res, m = ejecutar("lecturas_saldo_via_gateway", tareas, a.hilos)
    resultado["escenarios"].append(m)
    v.check(m["codigos_http"].get("200", 0) == a.lecturas, "todas las lecturas respondieron 200")
    if a.comparar_directo:
        directo = a.comparar_directo.rstrip("/")
        tareas = [lambda i=i: cliente(directo).req("GET", f"/cuentas/{ids[i % len(ids)]}/saldo") for i in range(a.lecturas)]
        _, md = ejecutar("lecturas_saldo_directo_sin_gateway", tareas, a.hilos)
        resultado["escenarios"].append(md)
        resultado["costo_gateway_ms_p50"] = round(m["latencia_ms"]["p50"] - md["latencia_ms"]["p50"], 1)
        print(f"   costo del gateway (p50): {resultado['costo_gateway_ms_p50']} ms por solicitud")

    # ---------------- 3. Cuenta caliente ----------------
    monto_c = 100
    saldo_c = (a.caliente // 2) * monto_c   # alcanza exactamente para la mitad
    print(f"== 3. Cuenta caliente: {a.caliente} transferencias SIMULTANEAS de {monto_c} desde UNA cuenta con saldo {saldo_c}")
    _, hot, _, _ = C().req("POST", "/cuentas", {"titular": f"Carga {ejecucion} caliente", "saldoInicial": saldo_c})
    _, dst, _, _ = C().req("POST", "/cuentas", {"titular": f"Carga {ejecucion} destino", "saldoInicial": 0})
    total_inicial += saldo_c
    tareas = [transferir(hot["id"], dst["id"], monto_c) for _ in range(a.caliente)]
    res, m = ejecutar("cuenta_caliente", tareas, a.hilos)
    comp = sum(1 for r in res if r[0] == 201)
    rech = sum(1 for r in res if r[0] == 422 and (r[1] or {}).get("codigoMotivo") == "FONDOS_INSUFICIENTES")
    s_hot = float(C().req("GET", f"/cuentas/{hot['id']}/saldo")[1]["saldo"])
    s_dst = float(C().req("GET", f"/cuentas/{dst['id']}/saldo")[1]["saldo"])
    m.update({"completadas": comp, "rechazadas_fondos": rech, "saldo_final_origen": s_hot, "saldo_final_destino": s_dst})
    resultado["escenarios"].append(m)
    v.check(comp == a.caliente // 2, f"se completaron exactamente {a.caliente // 2} (las que alcanza el saldo): {comp}")
    v.check(rech == a.caliente - a.caliente // 2, f"el resto fue rechazado por FONDOS_INSUFICIENTES: {rech}")
    v.check(s_hot == 0 and s_dst == saldo_c, f"saldo final origen {s_hot} (nunca negativo) y destino {s_dst}")

    # ---------------- 4. Idempotencia ----------------
    print(f"== 4a. Idempotencia: {a.duplicados} solicitudes EN PARALELO con la MISMA Idempotency-Key")
    _, io, _, _ = C().req("POST", "/cuentas", {"titular": f"Carga {ejecucion} idem origen", "saldoInicial": 100000})
    _, idd, _, _ = C().req("POST", "/cuentas", {"titular": f"Carga {ejecucion} idem destino", "saldoInicial": 0})
    total_inicial += 100000
    clave = f"idem-{ejecucion}"
    tareas = [transferir(io["id"], idd["id"], 777, clave) for _ in range(a.duplicados)]
    res, m = ejecutar("idempotencia_misma_clave", tareas, a.hilos)
    tx_ids = {(r[1] or {}).get("id") for r in res if r[0] in (200, 201, 202)}
    originales = sum(1 for r in res if r[3].get("idempotent-replayed") == "false")
    time.sleep(1)
    s_io = float(C().req("GET", f"/cuentas/{io['id']}/saldo")[1]["saldo"])
    m.update({"ids_distintos": len(tx_ids), "procesadas_realmente": originales, "saldo_origen_final": s_io})
    resultado["escenarios"].append(m)
    v.check(len(tx_ids) == 1, f"todas las respuestas devuelven el MISMO id de transferencia ({len(tx_ids)} id distinto)")
    v.check(originales == 1, f"solo 1 solicitud se proceso realmente; {a.duplicados - 1} fueron respuestas idempotentes")
    v.check(s_io == 100000 - 777, f"el dinero se movio una sola vez: saldo origen {s_io}")

    print(f"== 4b. Idempotencia: {a.claves} claves x {a.repeticiones} repeticiones mezcladas en paralelo")
    claves = [f"idem-{ejecucion}-{k}" for k in range(a.claves)]
    trabajo = [c for c in claves for _ in range(a.repeticiones)]
    rnd.shuffle(trabajo)
    tareas = [transferir(io["id"], idd["id"], 10, c) for c in trabajo]
    res, m = ejecutar("idempotencia_claves_repetidas", tareas, a.hilos)
    por_clave = {}
    for c, r in zip(trabajo, res):
        por_clave.setdefault(c, set()).add((r[1] or {}).get("id"))
    time.sleep(1)
    s_io2 = float(C().req("GET", f"/cuentas/{io['id']}/saldo")[1]["saldo"])
    m.update({"transferencias_distintas": len({i for s in por_clave.values() for i in s}), "saldo_origen_final": s_io2})
    resultado["escenarios"].append(m)
    v.check(all(len(s) == 1 for s in por_clave.values()), "cada clave quedo asociada a una sola transferencia")
    v.check(s_io2 == s_io - 10 * a.claves, f"se debitaron exactamente {a.claves} transferencias de 10 (no {len(trabajo)})")

    # ---------------- 5. Invariantes ----------------
    print("== 5. Invariantes de dinero")
    todas = ids + [hot["id"], dst["id"], io["id"], idd["id"]]
    tareas = [lambda c=c: C().req("GET", f"/cuentas/{c}/saldo") for c in todas]
    res, _ = ejecutar("lectura_final", tareas, a.hilos)
    saldos = [float(r[1]["saldo"]) for r in res if r[0] == 200]
    total_final = round(sum(saldos), 2)
    resultado["invariantes"] = {"cuentas": len(todas), "total_inicial": total_inicial, "total_final": total_final,
                                "saldos_negativos": sum(1 for s in saldos if s < 0)}
    v.check(total_final == total_inicial, f"dinero conservado: total inicial {total_inicial} = total final {total_final}")
    v.check(all(s >= 0 for s in saldos), f"ningun saldo negativo en {len(saldos)} cuentas")

    total_sol = sum(e["solicitudes"] for e in resultado["escenarios"])
    total_tx = a.transferencias + a.caliente + a.duplicados + a.claves * a.repeticiones
    resultado.update({"solicitudes_totales": total_sol, "solicitudes_de_transferencia": total_tx,
                      "verificaciones_ok": len(v.ok), "verificaciones_fallidas": v.fallos})
    os.makedirs(a.salida, exist_ok=True)
    ruta = os.path.join(a.salida, f"carga-{time.strftime('%Y%m%d-%H%M%S')}.json")
    with open(ruta, "w", encoding="utf-8") as f:
        json.dump(resultado, f, ensure_ascii=False, indent=2)
    print(f"\n== RESULTADO: {total_tx} solicitudes de transferencia ({total_sol} solicitudes HTTP en total)")
    print(f"   verificaciones: {len(v.ok)} OK, {len(v.fallos)} fallidas -> {ruta}")
    sys.exit(1 if v.fallos else 0)


if __name__ == "__main__":
    main()
