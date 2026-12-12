#!/usr/bin/env python3
"""Modelo de presupuesto reproducible, sin acceso a AWS ni credenciales.

python scripts/estimar-costos.py
python scripts/estimar-costos.py --lambda-segundos 2 --reserva 20
Los importes son escenarios, no facturación ni resultados de rendimiento.
"""
import argparse,json
from decimal import Decimal, ROUND_HALF_UP
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]
D=lambda x:Decimal(str(x))
def money(x):return float(D(x).quantize(Decimal('0.01'),rounding=ROUND_HALF_UP))

def calculate(params,lambda_seconds=None,allowance=None,lambda_invocations=None,api_requests=None):
    p={k:D(v) for k,v in params['prices'].items()}
    h=D(params['hours_month']); reserve=D(params['operations_allowance_usd'] if allowance is None else allowance)
    sec=D(params['lambda_billed_seconds'] if lambda_seconds is None else lambda_seconds)
    inv=D(params['lambda_invocations_month'] if lambda_invocations is None else lambda_invocations)
    api=D(params['api_requests_month'] if api_requests is None else api_requests)
    if h<=0 or reserve<0 or sec<0 or inv<0 or api<0 or D(params['completed_transfers_month'])<=0:
        raise ValueError('Horas y transferencias deben ser positivas; los demás consumos no pueden ser negativos.')
    common={'Provisión de operación':reserve}
    rds=h*p['rds_postgresql_t4g_small_multiaz_hour']+D(20)*p['rds_gp3_multiaz_gb_month']
    alb=h*p['alb_hour']+h*p['alb_lcu_hour']+D(2)*h*p['ipv4_hour']
    rows=[
      ('A','EC2 t3.small actual',{'EC2':h*p['ec2_t3_small_hour'],'EBS 20 GB':D(20)*p['ebs_gp3_gb_month'],'Una IPv4':h*p['ipv4_hour'],**common}),
      ('B','EC2 t3.medium',{'EC2':h*p['ec2_t3_medium_hour'],'EBS 20 GB':D(20)*p['ebs_gp3_gb_month'],'Una IPv4':h*p['ipv4_hour'],**common}),
      ('C','Dos EC2 + ALB + RDS Multi-AZ',{'Dos EC2':D(2)*h*p['ec2_t3_small_hour'],'Dos EBS de 20 GB':D(40)*p['ebs_gp3_gb_month'],'Dos IPv4 EC2':D(2)*h*p['ipv4_hour'],'ALB, una LCU media y dos IPv4':alb,'RDS Multi-AZ y 20 GiB':rds,**common}),
      ('D','Fargate, seis tareas + ALB + RDS Multi-AZ',{'Seis tareas de 0.5 vCPU / 1 GiB':D(6)*h*(D('.5')*p['fargate_linux_x86_vcpu_hour']+p['fargate_linux_x86_gb_hour']),'Seis IPv4 de tareas':D(6)*h*p['ipv4_hour'],'ALB, una LCU media y dos IPv4':alb,'RDS Multi-AZ y 20 GiB':rds,**common}),
      ('E','Lambda + HTTP API + RDS Multi-AZ',{'Lambda GB-s':inv*D(params['lambda_memory_gb'])*sec*p['lambda_x86_gb_second'],'Lambda solicitudes':inv/D(1000000)*p['lambda_request_million'],'HTTP API':api/D(1000000)*p['http_api_request_million'],'RDS Multi-AZ y 20 GiB':rds,'RDS Proxy, dos vCPU':D(2)*h*p['rds_proxy_vcpu_hour'],'Dos NAT y dos IPv4':D(2)*h*(p['nat_gateway_hour']+p['ipv4_hour']),**common})]
    result=[]
    for code,name,items in rows:
        total=sum(items.values());direct=total-reserve
        result.append({'code':code,'architecture':name,'components':{k:money(v) for k,v in items.items()},'direct_usd':money(direct),'operations_allowance_usd':money(reserve),'budget_usd':money(total),'budget_with_contingency_usd':money(total*(1+D(params['contingency_fraction']))),'budget_per_1000_completed_transfers_usd':money(total/D(params['completed_transfers_month'])*1000)})
    return result

if __name__=='__main__':
    a=argparse.ArgumentParser(description=__doc__);a.add_argument('--parametros',type=Path,default=ROOT/'docs/mejoras/costos/parametros.json');a.add_argument('--lambda-segundos',type=float);a.add_argument('--lambda-invocaciones',type=int);a.add_argument('--solicitudes-api',type=int);a.add_argument('--reserva',type=float);a.add_argument('--json',action='store_true');a.add_argument('--verificar',action='store_true');a.add_argument('--guardar',type=Path);args=a.parse_args()
    params=json.loads(args.parametros.read_text(encoding='utf8'));result=calculate(params,args.lambda_segundos,args.reserva,args.lambda_invocaciones,args.solicitudes_api)
    document={'region':params['region'],'price_date':params['price_date'],'hours':params['hours_month'],'scenario_only':True,'architectures':result}
    if args.verificar:
        saved=json.loads((ROOT/'docs/mejoras/costos/resultado.json').read_text(encoding='utf8'))
        if saved['architectures']!=result:raise SystemExit('El resultado publicado no coincide con los parámetros. Regenerar y actualizar informe/presentación.')
    if args.guardar:args.guardar.write_text(json.dumps(document,ensure_ascii=False,indent=2)+'\n',encoding='utf8')
    if args.json:print(json.dumps(document,ensure_ascii=False,indent=2))
    else:
        print('USD/mes, 730 h, precios us-east-1. Escenario; no factura.\n')
        for row in result:print(f"{row['code']}: {row['budget_usd']:.2f} (directo {row['direct_usd']:.2f} + provisión {row['operations_allowance_usd']:.2f}); con contingencia 20%: {row['budget_with_contingency_usd']:.2f} — {row['architecture']}")
