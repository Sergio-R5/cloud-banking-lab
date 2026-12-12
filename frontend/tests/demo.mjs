// Prueba de navegador contra el stack real. No usa mocks de la API.
import {chromium} from 'playwright';
import fs from 'node:fs/promises';
import path from 'node:path';
import assert from 'node:assert/strict';
import {fileURLToPath} from 'node:url';
const repo=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'../..');
const base=(process.env.DEMO_URL || 'http://localhost:8090').replace(/\/$/,'');
const output=path.resolve(process.env.FRONTEND_EVIDENCE_DIR || path.join(repo,'evidencias/frontend'));
await fs.mkdir(output,{recursive:true});
const checks=[],errors=[];
function check(name,actual){assert.ok(actual,name);checks.push({name,passed:true});console.log('OK '+name);}
let token=process.env.ADMIN_TOKEN;
if(!token){const env=await fs.readFile(path.join(repo,'.env'),'utf8');token=env.match(/^ADMIN_TOKEN=(.+)$/m)?.[1].trim();}
assert.ok(token,'Se requiere ADMIN_TOKEN, no se imprime en el registro.');
const channel=process.env.BROWSER_CHANNEL || (process.platform==='win32' ? 'msedge' : undefined);
const browser=await chromium.launch({headless:true,...(channel ? {channel} : {})});
const page=await browser.newPage({viewport:{width:1440,height:1080}});
page.on('pageerror',e=>errors.push(e.message));
const api=async(url,body,admin=false)=>{const r=await page.request.fetch(base+url,{method:body ? 'POST':'GET',data:body,headers:admin ? {'X-Admin-Token':token} : {}});return {status:r.status(),data:await r.json()};};
const click=async(id)=>{await page.locator('#'+id).click();await page.waitForFunction(()=>!document.querySelector('#refresh').disabled,{timeout:90000});};
const form=async(formId,route)=>{const waiting=page.waitForResponse(r=>r.url()===base+route && r.request().method()==='POST');await page.locator('#'+formId+' button').first().click();const r=await waiting;await page.waitForFunction(()=>!document.querySelector('#refresh').disabled,{timeout:60000});return {status:r.status(),replay:r.headers()['idempotent-replayed'],data:await r.json()};};
let result={};
try {
  await page.goto(base+'/demo/');await page.getByText('● API disponible',{exact:true}).waitFor();
  check('API disponible a través del proxy de la interfaz',true);
  check('/demo redirige a /demo/',(await page.request.get(base+'/demo',{maxRedirects:0})).status()===308);
  check('Un archivo estático inexistente responde 404',(await page.request.get(base+'/demo/no-existe.js')).status()===404);
  check('El proxy no publica pruebas ni dependencias del frontend',(await page.request.get(base+'/demo/package.json')).status()===404 && (await page.request.get(base+'/demo/tests/demo.mjs')).status()===404);
  check('Las rutas internas siguen bloqueadas',(await page.request.post(base+'/cuentas/1/debitos',{data:{}})).status()===403);
  check('Administración sin token responde 401',(await api('/admin/circuit-breakers')).status===401);
  check('Datos inválidos rechazados por el backend: HTTP 400',(await api('/cuentas',{titular:'',saldoInicial:-1})).status===400);
  await page.locator('#holder').fill('Demo navegador A');await page.locator('#initial').fill('1000');
  const a=(await form('account-form','/cuentas')).data;check('Crear cuenta origen desde el formulario',Number.isSafeInteger(a.id));
  await page.locator('#holder').fill('Demo navegador B');await page.locator('#initial').fill('0');
  const b=(await form('account-form','/cuentas')).data;check('Crear cuenta destino desde el formulario',Number.isSafeInteger(b.id));
  await page.locator('#origin').selectOption(String(a.id));await page.locator('#destination').selectOption(String(b.id));
  await page.locator('#amount').fill('100');let r=await form('transfer-form','/transferencias');
  check('Transferencia exitosa: HTTP 201 y COMPLETADA',r.status===201 && r.data.estado==='COMPLETADA');const transferId=r.data.id;
  check('Saldos después del abono: 900 y 100',(await api(`/cuentas/${a.id}`)).data.saldo===900 && (await api(`/cuentas/${b.id}`)).data.saldo===100);
  r=await form('transfer-form','/transferencias');check('Reintento conserva UUID y no vuelve a debitar',r.data.id===transferId && r.replay==='true' && (await api(`/cuentas/${a.id}`)).data.saldo===900);
  await page.locator('#amount').fill('101');r=await form('transfer-form','/transferencias');check('Misma clave con datos distintos: HTTP 409 visible',r.status===409 && (await page.locator('#result').innerText()).includes('409'));
  await click('new-key');await page.locator('#amount').fill('10000');r=await form('transfer-form','/transferencias');
  check('Fondos insuficientes: rechazo de negocio visible',r.status===422 && r.data.estado==='RECHAZADA');
  check('Rechazo conserva saldo',(await api(`/cuentas/${a.id}`)).data.saldo===900);
  await click('inspect');check('Consulta de historial muestra estados reales',(await page.locator('#history').innerText()).includes('RECHAZADA'));
  await page.locator(`[data-movements="${a.id}"]`).click();await page.waitForFunction(()=>!document.querySelector('#refresh').disabled);
  check('Movimientos muestran débito y UUID',(await page.locator('#movements').innerText()).includes(transferId));
  await page.reload();await page.getByText('● API disponible',{exact:true}).waitFor();await page.locator(`[data-movements="${a.id}"]`).waitFor();check('IDs de cuenta se conservan al recargar',true);
  await click('duplicate');check('Cinco solicitudes concurrentes: un UUID y un débito',(await page.locator('#experiment').innerText()).includes('Idempotencia: verificación correcta'));
  await click('concurrent');check('Veinte solicitudes: 10 completadas, 10 rechazadas y saldo total conservado',(await page.locator('#experiment').innerText()).includes('Concurrencia: verificación correcta'));
  await page.locator('.operator summary').click();await page.locator('#admin-token').fill('token-invalido');await click('normal');
  check('Token inválido muestra el rechazo 401',(await page.locator('#toast').innerText()).includes('401'));
  await page.locator('#admin-token').fill(token);await click('normal');await click('reset-circuit');
  check('Token válido permite restablecer los dos circuitos',(await page.locator('#operator-result').innerText()).includes('CLOSED'));
  await click('failure');await page.locator('#origin').selectOption(String(a.id));await page.locator('#destination').selectOption(String(b.id));await click('new-key');await page.locator('#amount').fill('10');r=await form('transfer-form','/transferencias');
  check('Falla de crédito: compensación visible y origen recuperado',r.data.estado==='COMPENSADA' && (await api(`/cuentas/${a.id}`)).data.saldo===900);
  await click('inspect');check('Historial de la falla muestra la compensación',(await page.locator('#history').innerText()).includes('COMPENSADA'));
  await click('normal');await click('reset-circuit');await click('slow');await click('new-key');r=await form('transfer-form','/transferencias');
  check('Crédito lento se informa con el estado real, sin asumir falla',r.data.id && (await page.locator('#result').innerText()).includes(r.data.id) && (r.status!==202 || (await page.locator('#result').innerText()).includes('sigue en curso')));
  await click('normal');await click('reset-circuit');
  // Esperar al reconciliador, sin repetir una transferencia nueva.
  for(let i=0;i<35;i++){const state=(await api(`/transferencias/${r.data.id}`)).data.estado;if(['COMPLETADA','COMPENSADA','RECHAZADA'].includes(state)){r.data.estado=state;break;}await page.waitForTimeout(1000);}
  await click('inspect');check('La operación lenta alcanza un estado final consultable',['COMPLETADA','COMPENSADA','RECHAZADA'].includes(r.data.estado));
  check('Tras recuperar, las dos cuentas conservan 1000',(await api(`/cuentas/${a.id}`)).data.saldo+(await api(`/cuentas/${b.id}`)).data.saldo===1000);
  check('El token no se almacena en localStorage',!(await page.evaluate(()=>JSON.stringify(localStorage))).includes(token));
  await page.locator('#holder').fill('<img src=x onerror="window.__xss=true">');await page.locator('#initial').fill('0');
  await form('account-form','/cuentas');
  check('El titular se muestra como texto y no ejecuta HTML',await page.evaluate(()=>!window.__xss && document.querySelectorAll('#account-list img').length===0));
  await page.locator('#holder').fill('Cuenta Demo C');await page.locator('#initial').fill('1000');await page.locator('#lookup-id').fill('');
  await page.locator('#admin-token').fill('');await page.locator('.operator summary').click();
  await page.evaluate(()=>window.scrollTo(0,0));
  await page.screenshot({path:path.join(output,'demo-escritorio.png'),fullPage:true});
  await page.setViewportSize({width:390,height:844});await page.screenshot({path:path.join(output,'demo-movil.png'),fullPage:true});
  check('Vista móvil sin desbordamiento horizontal',await page.evaluate(()=>document.documentElement.scrollWidth<=window.innerWidth));
  check('Navegador sin errores JavaScript',errors.length===0);
  result={passed:true};
} catch(e) { result={passed:false,error:e.message};await page.screenshot({path:path.join(output,'fallo.png'),fullPage:true}).catch(()=>{});throw e; }
finally {
  // La prueba siempre desactiva la simulación, incluso si una aserción falla.
  await api('/admin/fallas',{modo:'NINGUNA'},true).catch(()=>{});
  for(const name of ['cuentas','cuentasCreditos'])await api(`/admin/circuit-breakers/${name}/reset`,{},true).catch(()=>{});
  await fs.writeFile(path.join(output,'resultado.json'),JSON.stringify({dateUtc:new Date().toISOString(),environment:'local Docker, PostgreSQL y ElasticMQ; navegador real sin mocks',...result,checks,errors},null,2));
  await browser.close();
}
