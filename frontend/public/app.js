const $ = (id) => document.getElementById(id);
const esc = (value) => String(value ?? '').replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const money = (value) => new Intl.NumberFormat('es-CL', {style:'currency', currency:'CLP', maximumFractionDigits:2}).format(Number(value));
const uuid = () => crypto.randomUUID();
let ids = [];
try { ids = JSON.parse(localStorage.getItem('nubebank-account-ids') || '[]').filter(Number.isSafeInteger).filter(n => n > 0).slice(-60); } catch { /* El navegador puede deshabilitar almacenamiento. */ }
let accounts = [], lastTransfer = null, busy = false, toastTimer;

async function request(path, {method='GET', body, key, admin=false}={}) {
  const headers = {};
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  if (key) headers['Idempotency-Key'] = key;
  if (admin) {
    const token = $('admin-token').value.trim();
    if (!token) throw new Error('Ingresa el token administrativo para usar este control.');
    headers['X-Admin-Token'] = token;
  }
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 45000);
  try {
    const response = await fetch(path, {method, headers, body:body === undefined ? undefined : JSON.stringify(body), signal:controller.signal, cache:'no-store'});
    const text = await response.text();
    let data;
    try { data = JSON.parse(text); } catch { data = {mensaje:text.slice(0,300) || 'Sin contenido'}; }
    return {status:response.status, ok:response.ok, replay:response.headers.get('Idempotent-Replayed') === 'true', data};
  } catch {
    throw new Error('No se pudo confirmar la respuesta de la API. Comprueba la conexión y reintenta con la misma clave para evitar duplicados.');
  } finally { clearTimeout(timeout); }
}
function requireOk(response) {
  if (!response.ok) throw new Error(`HTTP ${response.status}: ${response.data.mensaje || response.data.codigo || 'La API rechazó la solicitud'}`);
  return response.data;
}
function fail(error) {
  $('toast').textContent = error.message || String(error); $('toast').hidden = false;
  clearTimeout(toastTimer); toastTimer = setTimeout(() => { $('toast').hidden = true; }, 14000);
}
async function action(fn) {
  if (busy) return;
  busy = true;
  $('toast').hidden = true;
  const buttons = [...document.querySelectorAll('button')].map(b => [b,b.disabled]);
  buttons.forEach(([b]) => { b.disabled = true; });
  try { await fn(); } catch (e) { fail(e); }
  finally { buttons.forEach(([b,disabled]) => { b.disabled=disabled; }); $('inspect').disabled = !lastTransfer; busy=false; }
}
function remember(id) {
  if (!ids.includes(id)) ids.push(id);
  ids = ids.slice(-60);
  try { localStorage.setItem('nubebank-account-ids', JSON.stringify(ids)); } catch { /* Solo se guardan IDs, nunca el token. */ }
}
async function createAccount(titular, saldoInicial) {
  const data = requireOk(await request('/cuentas', {method:'POST', body:{titular,saldoInicial}}));
  remember(data.id); return data;
}
async function refresh() {
  const loaded = await Promise.all(ids.map(async id => {
    const r = await request(`/cuentas/${id}`);
    return r.ok ? r.data : {id,titular:`Cuenta ${id}`,error:`HTTP ${r.status}: no disponible`};
  }));
  accounts = loaded;
  $('account-list').innerHTML = loaded.length ? loaded.map(a => `<article class="account-card"><div><small>CUENTA #${esc(a.id)}</small><h3>${esc(a.titular)}</h3>${a.error ? `<p>${esc(a.error)}</p>` : `<div class="balance">${money(a.saldo)}</div><span class="state">${esc(a.estado)}</span>`}</div><button class="secondary" data-movements="${a.id}" ${a.error ? 'disabled' : ''}>Movimientos</button></article>`).join('') : '<p class="empty">Crea tu primera cuenta para comenzar.</p>';
  const usable = loaded.filter(a => !a.error);
  for (const name of ['origin','destination']) {
    const previous = $(name).value;
    $(name).innerHTML = usable.length ? usable.map(a => `<option value="${a.id}">#${a.id} · ${esc(a.titular)}</option>`).join('') : '<option value="">Crea una cuenta</option>';
    if (usable.some(a => String(a.id) === previous)) $(name).value = previous;
    else if (name === 'destination' && usable.length > 1) $(name).value = usable[1].id;
  }
}
function renderResponse(r) {
  const d=r.data;
  if (d.id) lastTransfer=d.id;
  const labels = {COMPLETADA:'Transferencia completada',COMPENSADA:'Monto devuelto al origen',RECHAZADA:'Transferencia rechazada',EN_REVISION:'Operación en revisión',PENDIENTE:'Operación en curso',DEBITADA:'Débito registrado, operación en curso',VERIFICANDO:'Verificando el resultado'};
  $('result').innerHTML = `<span class="status">HTTP ${r.status}${r.replay ? ' · SOLICITUD REPETIDA' : ''}</span><h3>${esc(labels[d.estado] || d.estado || 'Respuesta de la API')}</h3><p>${esc(d.motivo || d.mensaje || d.codigoMotivo || 'Consulta los movimientos y el historial para seguir la operación.')}</p>${d.id ? `<p><strong>UUID</strong><br>${esc(d.id)}</p>` : ''}${r.status === 202 ? '<p>La operación sigue en curso. Actualiza su estado antes de iniciar otra.</p>' : ''}`;
  $('raw').textContent=JSON.stringify(r,null,2);
  $('history').textContent=''; $('inspect').disabled=!lastTransfer;
}
async function inspectTransfer() {
  if (!lastTransfer) return;
  const [r,h,n] = await Promise.all([request(`/transferencias/${lastTransfer}`),request(`/transferencias/${lastTransfer}/historial`),request(`/notificaciones?transferenciaId=${lastTransfer}`)]);
  requireOk(r); renderResponse(r);
  const history=requireOk(h), notifications=requireOk(n);
  $('history').innerHTML = '<strong>Historial de la Saga</strong><ol>'+history.map(row => `<li>${esc(row.estado || row.estado_nuevo || row.estado_destino || JSON.stringify(row))}${row.detalle ? ': '+esc(row.detalle) : ''}</li>`).join('')+`</ol><p>Notificaciones recibidas: ${notifications.length}. La entrega de eventos es asíncrona.</p>`;
  await refresh();
}
async function submitTransfer() {
  const body={cuentaOrigen:Number($('origin').value),cuentaDestino:Number($('destination').value),monto:Number($('amount').value)};
  if (body.cuentaOrigen === body.cuentaDestino) throw new Error('Selecciona dos cuentas distintas.');
  renderResponse(await request('/transferencias', {method:'POST',body,key:$('key').value.trim()}));
  await refresh();
}
async function experiment(type) {
  $('experiment').textContent='Creando cuentas y enviando solicitudes reales…';
  try {
    const tag=new Date().toISOString().slice(11,19);
    const a=await createAccount(`${type} origen ${tag}`,1000), b=await createAccount(`${type} destino ${tag}`,0);
    const shared=uuid(), count=type === 'Idempotencia' ? 5 : 20;
    const results=await Promise.all(Array.from({length:count},() => request('/transferencias',{method:'POST',key:type === 'Idempotencia' ? shared : uuid(),body:{cuentaOrigen:a.id,cuentaDestino:b.id,monto:100}})));
    // Un duplicado puede responder 202 mientras el primer envío sigue trabajando.
    // Consultar el UUID permite evaluar el resultado final sin volver a transferir.
    const pendingInitially=results.filter(r=>r.status===202).length;
    const finalStates=new Map();
    for(const id of new Set(results.map(r=>r.data.id).filter(Boolean))) {
      for(let attempt=0;attempt<15;attempt++) {
        const r=await request(`/transferencias/${id}`);
        if(r.ok)finalStates.set(id,r.data);
        if(['COMPLETADA','COMPENSADA','RECHAZADA'].includes(r.data.estado))break;
        await new Promise(resolve=>setTimeout(resolve,1000));
      }
    }
    const observed=results.map(r=>({...r,initialState:r.data.estado,data:finalStates.get(r.data.id) || r.data}));
    const [ar,br,mr] = await Promise.all([request(`/cuentas/${a.id}`),request(`/cuentas/${b.id}`),request(`/cuentas/${a.id}/movimientos`)]);
    const aa=requireOk(ar),bb=requireOk(br),movements=requireOk(mr);
    const unique=[...new Set(results.map(r=>r.data.id).filter(Boolean))];
    const completed=observed.filter(r=>r.data.estado === 'COMPLETADA').length;
    const rejected=observed.filter(r=>r.data.estado === 'RECHAZADA' && r.data.codigoMotivo === 'FONDOS_INSUFICIENTES').length;
    const total=Number(aa.saldo)+Number(bb.saldo), debits=movements.filter(m=>m.tipo === 'DEBITO').length;
    const passed=type === 'Idempotencia' ? completed===5 && unique.length===1 && debits===1 && Number(aa.saldo)===900 && Number(bb.saldo)===100 : completed===10 && rejected===10 && debits===10 && Number(aa.saldo)===0 && Number(bb.saldo)===1000;
    $('experiment').innerHTML=`<strong>${esc(type)}: ${passed ? 'verificación correcta' : 'resultado distinto del esperado, revisar evidencia'}</strong><p>${count} solicitudes concurrentes · ${unique.length} UUID distintos · ${debits} débitos reales</p><p>Solicitudes cuyo UUID terminó COMPLETADA: ${completed}. Rechazos por fondos: ${rejected}. Otras: ${count-completed-rejected}. Respuestas iniciales HTTP 202: ${pendingInitially}.</p><p>Origen #${a.id}: ${money(aa.saldo)} · Destino #${b.id}: ${money(bb.saldo)}<br>Total inicial: ${money(1000)} · Total final: ${money(total)}</p><p>Expectativa con cuentas aisladas y sin fallas: ${type === 'Idempotencia' ? 'un UUID y un débito' : '10 completadas y 10 rechazos por fondos'}.</p>`;
    $('raw').textContent=JSON.stringify({type,passed,origin:a.id,destination:b.id,total,debits,results:observed},null,2);
    if (unique.length) lastTransfer=unique[0];
    await refresh();
  } catch(e) { $('experiment').textContent='Prueba incompleta: '+e.message; throw e; }
}
async function adminMode(modo) {
  const data=requireOk(await request('/admin/fallas',{method:'POST',body:{modo,demoraMs:modo === 'LENTO' ? 4000 : 0},admin:true}));
  $('operator-result').textContent=`Modo confirmado por la API: ${data.modo}.`;
}
$('key').value=uuid();
$('account-form').addEventListener('submit',e=>{e.preventDefault();action(async()=>{const a=await createAccount($('holder').value.trim(),Number($('initial').value));await refresh();$('lookup-id').value=a.id;});});
$('lookup-form').addEventListener('submit',e=>{e.preventDefault();action(async()=>{const a=requireOk(await request(`/cuentas/${Number($('lookup-id').value)}`));remember(a.id);await refresh();});});
$('refresh').onclick=()=>action(refresh);
$('new-key').onclick=()=>{$('key').value=uuid();};
$('transfer-form').addEventListener('submit',e=>{e.preventDefault();action(submitTransfer);});
$('inspect').onclick=()=>action(inspectTransfer);
$('duplicate').onclick=()=>action(()=>experiment('Idempotencia'));
$('concurrent').onclick=()=>action(()=>experiment('Concurrencia'));
$('normal').onclick=()=>action(()=>adminMode('NINGUNA'));
$('failure').onclick=()=>action(()=>adminMode('ERROR'));
$('slow').onclick=()=>action(()=>adminMode('LENTO'));
$('circuit').onclick=()=>action(async()=>{$('operator-result').textContent=JSON.stringify(requireOk(await request('/admin/circuit-breakers',{admin:true})));});
$('reset-circuit').onclick=()=>action(async()=>{const results=[];for(const name of ['cuentas','cuentasCreditos'])results.push(requireOk(await request(`/admin/circuit-breakers/${name}/reset`,{method:'POST',admin:true})));$('operator-result').textContent=JSON.stringify(results);});
$('account-list').onclick=e=>{const button=e.target.closest('[data-movements]');if(button)action(async()=>{const rows=requireOk(await request(`/cuentas/${button.dataset.movements}/movimientos`));$('movements').innerHTML=rows.length ? '<table><thead><tr><th>Tipo</th><th>Monto</th><th>Transferencia</th></tr></thead><tbody>'+rows.map(m=>`<tr><td>${esc(m.tipo)}</td><td>${money(m.monto)}</td><td>${esc(m.transferenciaId)}</td></tr>`).join('')+'</tbody></table>' : '<p>Esta cuenta todavía no tiene movimientos.</p>';$('movements-panel').open=true;});};
(async()=>{try {const r=await request('/actuator/health');$('connection').textContent=r.ok && r.data.status === 'UP' ? '● API disponible' : `API: HTTP ${r.status}`;await refresh();}catch(e){$('connection').textContent='API sin respuesta';fail(e);}})();
