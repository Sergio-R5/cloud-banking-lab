#!/usr/bin/env python3
"""Pruebas locales adicionales. Usa datos nuevos y requiere Python 3 y Docker Compose.

Ejecutar desde la raíz: python scripts/pruebas-integracion.py
La prueba de recuperación detiene brevemente cuentas-service y lo reinicia.
No ejecutar mientras otro integrante use el mismo entorno o corra demo.sh.
No elimina datos ni recursos AWS. No imprime secretos.
"""
import concurrent.futures as futures
import datetime
import json
import os
from pathlib import Path
import subprocess
import time
import urllib.error
import urllib.request
import uuid
from collections import Counter
from decimal import Decimal

ROOT=Path(__file__).resolve().parents[1]
BASE=os.environ.get('BASE_URL','http://localhost:8080').rstrip('/')
if BASE not in ('http://localhost:8080','http://127.0.0.1:8080'):
    raise SystemExit('Esta prueba detiene un contenedor local. Usar solo localhost:8080.')
env={}
if (ROOT/'.env').exists():
    env=dict(line.split('=',1) for line in (ROOT/'.env').read_text().splitlines() if '=' in line and not line.startswith('#'))
TOKEN=os.environ.get('ADMIN_TOKEN',env.get('ADMIN_TOKEN',''))
if not TOKEN:raise SystemExit('Falta ADMIN_TOKEN en entorno o .env')
RUN='integracion-'+uuid.uuid4().hex[:12]
RESULTS=[]

def http(method,path,data=None,key=None,admin=False):
    headers={'Content-Type':'application/json','X-Correlation-Id':RUN}
    if key:headers['Idempotency-Key']=key
    if admin:headers['X-Admin-Token']=TOKEN
    req=urllib.request.Request(BASE+path,data=json.dumps(data).encode() if data is not None else None,headers=headers,method=method)
    try:
        with urllib.request.urlopen(req,timeout=35) as r:return r.status,json.load(r),dict(r.headers)
    except urllib.error.HTTPError as e:
        return e.code,json.loads(e.read()),dict(e.headers)

def expect(condition,message):
    if not condition:raise AssertionError(message)

def account(amount):
    status,data,_=http('POST','/cuentas',{'titular':RUN,'saldoInicial':amount})
    expect(status==201,f'Crear cuenta respondió {status}')
    return data['id']

def transfer(a,b,amount,key=None):
    return http('POST','/transferencias',{'cuentaOrigen':a,'cuentaDestino':b,'monto':amount},key or str(uuid.uuid4()))

def balance(a):
    status,data,_=http('GET',f'/cuentas/{a}/saldo')
    expect(status==200,f'Saldo respondió {status}')
    return Decimal(str(data['saldo']))

def movements(a):return http('GET',f'/cuentas/{a}/movimientos')[1]

def compose(*args):
    return subprocess.run(['docker','compose',*args],cwd=ROOT,text=True,capture_output=True)

def sql(user,statement):
    return compose('exec','-T','postgres','psql','-X','-v','ON_ERROR_STOP=1','-U',user,'-d','banking','-At','-c',statement)

def wait_state(tx,states,seconds=90):
    until=time.monotonic()+seconds
    while time.monotonic()<until:
        status,data,_=http('GET','/transferencias/'+tx)
        if status==200 and data['estado'] in states:return data
        time.sleep(1)
    raise AssertionError(f'Transferencia {tx} no llegó a {states}')

def test(name,fn):
    start=time.monotonic()
    try:
        details=fn()
        RESULTS.append({'test':name,'result':'PASS','seconds':round(time.monotonic()-start,2),'details':details})
        print('PASS '+name,flush=True)
    except Exception as e:
        RESULTS.append({'test':name,'result':'FAIL','seconds':round(time.monotonic()-start,2),'error':str(e)})
        print('FAIL '+name+': '+str(e),flush=True)

def concurrent_funds():
    trials=[]
    for _ in range(3):
        a,b=account(1000),account(0)
        with futures.ThreadPoolExecutor(max_workers=12) as pool:
            replies=list(pool.map(lambda n:transfer(a,b,30),range(50)))
        counts=Counter(code for code,_,_ in replies)
        expect(counts=={201:33,422:17},f'Respuestas inesperadas: {dict(counts)}')
        expect(balance(a)==10 and balance(b)==990,'Cuadratura final incorrecta')
        debit,credit=movements(a),movements(b)
        expect(len(debit)==33 and len(credit)==33,'Número de movimientos incorrecto')
        expect(all(Decimal(str(m['saldoResultante']))>=0 for m in debit+credit),'Saldo registrado negativo')
        expect(all(x['codigoMotivo']=='FONDOS_INSUFICIENTES' for status,x,_ in replies if status==422),'Rechazo por causa inesperada')
        trials.append({'source':a,'destination':b,'requests':50,'workers':12,'completed':33,'insufficient_funds':17,'balances':[10,990],'total':1000})
    return trials

def parallel_duplicate():
    a,b=account(1000),account(0)
    key=str(uuid.uuid4())
    with futures.ThreadPoolExecutor(max_workers=16) as pool:
        replies=list(pool.map(lambda n:transfer(a,b,100,key),range(32)))
    expect(all(status in (201,202) for status,_,_ in replies),'Duplicado paralelo produjo error')
    ids={data['id'] for _,data,_ in replies}
    expect(len(ids)==1,'Una key generó más de una transferencia')
    tx=next(iter(ids));wait_state(tx,{'COMPLETADA'})
    expect(balance(a)==900 and balance(b)==100,'Duplicado movió saldo más de una vez')
    expect(len(movements(a))==1 and len(movements(b))==1,'Duplicado generó movimientos extra')
    until=time.monotonic()+20
    events=[]
    while time.monotonic()<until:
        events=http('GET','/notificaciones?transferenciaId='+tx)[1]
        if events:break
        time.sleep(1)
    expect(len(events)==1,'No se recibió exactamente una notificación')
    return {'requests':32,'workers':16,'unique_transfer_ids':1,'source':a,'destination':b,'balances':[900,100],'notification_count':len(events),'http_counts':dict(Counter(x[0] for x in replies))}

def parallel_conflict():
    a,b=account(1000),account(0)
    key=str(uuid.uuid4())
    with futures.ThreadPoolExecutor(max_workers=2) as pool:
        replies=list(pool.map(lambda amount:transfer(a,b,amount,key),[100,200]))
    expect(Counter(x[0] for x in replies)=={201:1,409:1},'Conflicto paralelo no se resolvió 201/409')
    accepted=next(data for status,data,_ in replies if status==201)
    expect(balance(a)==1000-Decimal(str(accepted['monto'])),'Saldo origen incorrecto')
    expect(balance(a)+balance(b)==1000,'Conflicto rompió cuadratura')
    expect(len(movements(a))==1 and len(movements(b))==1,'Conflicto duplicó movimientos')
    return {'source':a,'destination':b,'http_counts':{'201':1,'409':1},'accepted_amount':accepted['monto'],'total':1000}

def schema_isolation():
    checks=[]
    for user,table in [('cuentas_app','cuentas.cuentas'),('transferencias_app','transferencias.transferencias')]:
        result=sql(user,'SELECT count(*) FROM '+table)
        expect(result.returncode==0,f'{user} no pudo consultar su tabla')
        checks.append({'user':user,'table':table,'access':'allowed'})
    for user,table in [('cuentas_app','transferencias.transferencias'),('transferencias_app','cuentas.cuentas')]:
        result=sql(user,'SELECT count(*) FROM '+table)
        expect(result.returncode!=0 and 'permission denied for schema' in result.stderr,f'No se comprobó denegación de {user}')
        checks.append({'user':user,'table':table,'access':'denied','error':result.stderr.strip()})
    return checks

def db_constraint():
    a=account(50)
    result=sql('cuentas_app',f'BEGIN; UPDATE cuentas.cuentas SET saldo=-1 WHERE id={a}; ROLLBACK;')
    expect(result.returncode!=0 and 'ck_cuentas_saldo_no_negativo' in result.stderr,'CHECK no bloqueó saldo negativo')
    expect(balance(a)==50,'La consulta fallida dejó cambios')
    return {'account':a,'attempted_balance':-1,'balance_after':50,'constraint':'ck_cuentas_saldo_no_negativo','rejected':True}

def recovery_restart():
    a,b=account(1000),account(0)
    key=str(uuid.uuid4());pool=futures.ThreadPoolExecutor(max_workers=1)
    stopped=False;operation=None;tx=None
    try:
        http('POST','/admin/circuit-breakers/cuentasCreditos/reset',admin=True)
        status,_,_=http('POST','/admin/fallas',{'modo':'LENTO','demoraMs':4000},admin=True)
        expect(status==200,'No se configuró falla LENTO')
        operation=pool.submit(transfer,a,b,100,key)
        until=time.monotonic()+6
        while time.monotonic()<until:
            r=sql('transferencias_app',f"SELECT id::text||'|'||estado FROM transferencias.transferencias WHERE idempotency_key='{key}'")
            text=r.stdout.strip()
            if text and '|' in text:
                tx,state=text.split('|',1)
                if state=='DEBITADA':break
            time.sleep(0.1)
        else:raise AssertionError('No se observó DEBITADA antes de detener cuentas')
        stopped=True
        result=compose('stop','--timeout','0','cuentas')
        expect(result.returncode==0,'No se pudo detener cuentas')
        status,data,_=operation.result(timeout=40)
        expect(status==202 and data['estado']=='EN_REVISION',f'Esperaba EN_REVISION tras caída: {status}/{data.get("estado")}')
    finally:
        if stopped:
            result=compose('start','cuentas')
            expect(result.returncode==0,'No se pudo reiniciar cuentas')
            until=time.monotonic()+40
            while time.monotonic()<until:
                try:
                    if http('POST','/admin/fallas',{'modo':'NINGUNA'},admin=True)[0]==200:break
                except Exception:pass
                time.sleep(1)
        else:
            http('POST','/admin/fallas',{'modo':'NINGUNA'},admin=True)
        pool.shutdown(wait=True)
    final=wait_state(tx,{'COMPLETADA','COMPENSADA','RECHAZADA'})
    expect(final['estado']=='COMPLETADA','La recuperación no completó el crédito pendiente')
    expect(balance(a)==900 and balance(b)==100,'Recuperación dejó saldos incorrectos')
    expect(len(movements(a))==1 and len(movements(b))==1,'Recuperación duplicó movimientos')
    return {'source':a,'destination':b,'transfer_id':tx,'observed_before_stop':'DEBITADA','response_while_down':'EN_REVISION','final_state':final['estado'],'final_reason':final.get('codigoMotivo'),'balances':[900,100],'total':1000}

if __name__=='__main__':
    http('POST','/admin/fallas',{'modo':'NINGUNA'},admin=True)
    for name,fn in [('concurrent_funds_3x50',concurrent_funds),('same_key_32_parallel',parallel_duplicate),('same_key_different_payload_parallel',parallel_conflict),('schema_isolation',schema_isolation),('database_nonnegative_constraint',db_constraint),('recovery_after_cuentas_restart',recovery_restart)]:
        test(name,fn)
    summary={'run':RUN,'date_utc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'base_url':BASE,'results':RESULTS,'passed':sum(x['result']=='PASS' for x in RESULTS),'failed':sum(x['result']=='FAIL' for x in RESULTS)}
    out=ROOT/'evidencias';out.mkdir(exist_ok=True)
    path=out/(RUN+'.json');path.write_text(json.dumps(summary,ensure_ascii=False,indent=2)+'\n',encoding='utf8')
    print(json.dumps({'passed':summary['passed'],'failed':summary['failed'],'report':str(path)}),flush=True)
    raise SystemExit(1 if summary['failed'] else 0)
