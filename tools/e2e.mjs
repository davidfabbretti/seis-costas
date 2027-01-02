// Prueba los clientes web en Chrome real: la TV crea la partida y el celular juega tocando la pantalla.
// Uso: node tools/e2e.mjs <url> <códigoTV> <carpeta de capturas>
import { spawn } from 'node:child_process'
import { mkdtempSync, writeFileSync, rmSync, existsSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
const [base, code, out] = process.argv.slice(2), sleep = ms => new Promise(r => setTimeout(r, ms))
const profile = mkdtempSync(join(tmpdir(), 'sc-')), port = Number(process.env.CDP_PORT ?? 19333)
if (await fetch(`http://127.0.0.1:${port}/json/version`).then(() => true, () => false)) { console.error(`FALLA: el puerto ${port} ya lo usa otro Chrome; elegí otro con CDP_PORT`); process.exit(1) }
const chrome = spawn(process.env.CHROME ?? '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome', ['--headless=new', `--remote-debugging-port=${port}`, `--user-data-dir=${profile}`, '--no-first-run', 'about:blank'], { stdio: 'ignore' })
const end = c => { chrome.once('exit', () => { try { rmSync(profile, { recursive: true, force: true, maxRetries: 5 }) } catch {} process.exit(c) }); chrome.kill() }
process.on('exit', () => chrome.kill('SIGKILL')) // tampoco queda abierto si algo falla
setTimeout(() => { console.error('FALLA: se agotó el tiempo'); end(1) }, 200_000)
process.on('unhandledRejection', e => { console.error('FALLA:', e); end(1) })
const errors = []
async function page(url, width, height, mobile, first) {
  let t
  for (let i = 0; !t && i < 50; i++) try { t = await (await fetch(`http://127.0.0.1:${port}/json/new?about:blank`, { method: 'PUT' })).json() } catch { await sleep(100) }
  const ws = new WebSocket(t.webSocketDebuggerUrl), wait = new Map(); let n = 0
  await new Promise(r => ws.onopen = r)
  ws.onmessage = e => {
    const m = JSON.parse(e.data)
    if (m.id) { wait.get(m.id)(m.result ?? m); wait.delete(m.id) }
    if (m.method === 'Runtime.exceptionThrown') errors.push(m.params.exceptionDetails.exception?.description ?? m.params.exceptionDetails.text)
    if (m.method === 'Log.entryAdded' && m.params.entry.level === 'error' && !/favicon/.test(m.params.entry.url ?? '')) errors.push(`${m.params.entry.text} · ${m.params.entry.url} · en ${new URL(url).pathname}`)
  }
  const cdp = (method, params = {}) => new Promise(r => { wait.set(++n, r); ws.send(JSON.stringify({ id: n, method, params })) })
  await cdp('Runtime.enable'); await cdp('Log.enable'); await cdp('Page.enable')
  await cdp('Emulation.setFocusEmulationEnabled', { enabled: true }) // las dos páginas cuentan como visibles
  await cdp('Emulation.setDeviceMetricsOverride', { width, height, deviceScaleFactor: mobile ? 2 : 1, mobile })
  if (first) await cdp('Page.addScriptToEvaluateOnNewDocument', { source: first })
  await cdp('Page.navigate', { url })
  const ev = async x => (await cdp('Runtime.evaluate', { expression: `(()=>{${x}})()`, returnByValue: true })).result?.value
  const until = async (x, what, tries = 100) => { for (let i = 0; i < tries; i++) { if (await ev(`return !!(${x})`)) return; await sleep(80) } throw new Error('No apareció: ' + what + ' · ' + await ev(`return document.querySelector('.status')?.textContent??location.href`)) }
  return {
    cdp, ev, until,
    click: text => ev(`const b=[...document.querySelectorAll('button')].filter(b=>!b.disabled&&b.textContent.startsWith(${JSON.stringify(text)})).pop();b?.click();return !!b`),
    shot: async f => writeFileSync(join(out, f + '.png'), Buffer.from((await cdp('Page.captureScreenshot')).data, 'base64')),
  }
}
const tv = await page(base + '/tv', 1920, 1080, false)
await tv.until(`document.querySelector('#code')`, 'emparejar')
// Bienvenida: el video corre, después aparece el menú con foco; una tecla lo saltea sin apretar nada.
const hidden = `(getComputedStyle(document.querySelector('.join')).visibility==='hidden')`
await sleep(Math.max(0, 1700 - await tv.ev(`return document.querySelector('#hd')?.getAnimations()[0]?.currentTime??1e9`))); await tv.shot('tv-logo')
if (!await tv.ev(`const v=document.querySelector('#scene video');return !!document.querySelector('#hd')&&${hidden}&&v&&!v.currentTime`)) errors.push('La presentación de HD Soluciones no aparece o el video arrancó antes')
await tv.until(`document.querySelector('#scene video')?.currentTime>.8&&${hidden}&&!document.querySelector('#hd')`, 'video de bienvenida'); await tv.shot('tv-intro')
await tv.until(`!${hidden}&&document.activeElement.id==='code'`, 'código después del video'); await sleep(1100); await tv.shot('tv-codigo')
await tv.until(`document.querySelector('#scene video')?.currentTime>13`, 'faros encendidos', 200); await tv.shot('tv-faros')
await tv.until(`!document.querySelector('#scene video')`, 'fin del video'); await tv.shot('tv-fondo')
await tv.ev(`document.querySelector('#code').value=${JSON.stringify(code)};document.querySelector('form').requestSubmit()`)
await tv.until(`document.querySelector('#new')`, 'menú'); await tv.cdp('Page.reload'); await sleep(300)
await tv.until(`document.querySelector('#new')&&document.querySelector('#scene video')&&${hidden}`, 'menú oculto durante el video')
for (const type of ['keyDown', 'keyUp']) await tv.cdp('Input.dispatchKeyEvent', { type, key: 'Enter', code: 'Enter', windowsVirtualKeyCode: 13, text: type === 'keyDown' ? '\r' : undefined })
await sleep(1200)
if (!await tv.ev(`return document.activeElement.id==='new'&&!${hidden}`)) errors.push('La tecla no salteó el video o apretó un botón')
for (const [w, hh] of [[960, 540], [1280, 720], [1920, 1080]]) {
  await tv.cdp('Emulation.setDeviceMetricsOverride', { width: w, height: hh, deviceScaleFactor: 1, mobile: false }); await sleep(150); await tv.shot('tv-menu-' + w)
  if (!await tv.ev(`const c=document.querySelector('.credit a').getBoundingClientRect();return document.querySelector('.credit a').href==='https://www.hdsoluciones.com.ar/'&&[...document.querySelectorAll('.join button')].every(b=>{const r=b.getBoundingClientRect();return r.right<=c.left||r.bottom<=c.top||r.left>=c.right})`)) errors.push('El crédito falta o se encima con un botón en ' + w)
  if (!await tv.ev(`return [...document.querySelectorAll('.join h1,.join p,.join button,#get')].every(x=>{const r=x.getBoundingClientRect();return r.left>=0&&r.top>=0&&r.right<=innerWidth&&r.bottom<=innerHeight})`)) errors.push('El menú de la TV no entra en ' + w)
}
// La app se ofrece en un navegador, sin tapar nada, y no dentro de la app.
const getFree = () => tv.ev(`const g=document.querySelector('#get')?.getBoundingClientRect();return !!g&&[...document.querySelectorAll('.join button,.join .credit')].every(x=>{const r=x.getBoundingClientRect();return r.right<=g.left||g.right<=r.left||r.bottom<=g.top||g.bottom<=r.top})`)
/** Al volver de otra página el video del fondo sigue: no queda congelado a mitad. */
const moving = async from => { const at = () => tv.ev(`return document.querySelector('#scene video:not(.gone)')?.currentTime??null`), t0 = await at(); await sleep(500); const t1 = await at(); if (t0 !== null && t1 !== null && !(t1 > t0)) errors.push('El video quedó congelado al volver de ' + from) }
if (!await getFree()) errors.push('La TV no ofrece la app, o el enlace tapa algo')
await tv.ev(`document.querySelector('#get').click()`); await tv.until(`location.pathname==='/app'&&document.activeElement.id==='apk'`, 'página de la app')
const apk = await fetch(await tv.ev(`return document.activeElement.href`))
if (!/android\.package/.test(apk.headers.get('content-type')) || (await apk.arrayBuffer()).byteLength < 1e6) errors.push('No se puede bajar la app')
for (const [w, hh] of [[390, 844], [960, 540], [1280, 720], [1920, 1080]]) {
  await tv.cdp('Emulation.setDeviceMetricsOverride', { width: w, height: hh, deviceScaleFactor: 1, mobile: false }); await sleep(150); await tv.shot('tv-app-' + w)
  if (!await tv.ev(`return document.documentElement.scrollWidth<=innerWidth&&document.querySelector('#apk').getBoundingClientRect().bottom<=innerHeight&&[...document.querySelectorAll('.help code')].every(x=>x.scrollWidth<=x.clientWidth)&&document.querySelector('.help code').textContent===location.origin+'/app'`)) errors.push('La página de la app no entra en ' + w)
}
for (const [key, x] of [['ArrowRight', 'Volver'], ['ArrowLeft', 'Descargar la app']]) { await tv.cdp('Input.dispatchKeyEvent', { type: 'keyDown', key, code: key }); if (!await tv.ev(`return document.activeElement.textContent==='${x}'`)) errors.push(`En la página de la app, ${key} no lleva a ${x}`) }
await tv.cdp('Input.dispatchKeyEvent', { type: 'keyDown', key: 'Escape', code: 'Escape' }); await tv.until(`location.pathname==='/tv'&&document.querySelector('#new')&&!${hidden}`, 'volver de la página de la app')
await moving('la página de la app')
const inApp = await page(base + '/tv', 960, 540, false, `window.SeisCostasApp={postMessage(){}}`)
await inApp.until(`document.querySelector('#new')`, 'menú en la app'); if (await inApp.ev(`return !!document.querySelector('#get')`)) errors.push('La app ofrece descargarse a sí misma')
// Ranking: entra completo en cada tamaño y Atrás vuelve al menú, con el foco donde estaba.
/** Mientras se ve un clip, el primer toque lo saltea en vez de apretar el botón. */
const noClip = () => tv.until(`!document.querySelector('#fx .clip,#fx .roll')`, 'fin del clip') // después de los dados puede venir el de la Bruma
/** Una jugada de último momento puede traer su clip con la partida ya en pausa: se espera también ese. */
const pause = async what => { await noClip(); await tv.ev(`document.querySelector('#options').click()`); await tv.until(`document.activeElement.id==='pause'`, 'opciones'); await tv.click('Pausar'); await tv.until(`document.querySelector('#finish')`, what); await noClip() }
await tv.click('Ranking'); await tv.until(`document.querySelector('#rank')&&document.activeElement.id==='keep'`, 'ranking')
for (const [w, hh] of [[960, 540], [1280, 720], [1920, 1080]]) {
  await tv.cdp('Emulation.setDeviceMetricsOverride', { width: w, height: hh, deviceScaleFactor: 1, mobile: false }); await sleep(150); await tv.shot('tv-ranking-' + w)
  if (!await tv.ev(`const a=[...document.querySelectorAll('#rank h1,#rank table,#rank header+p,#rank small,#rank button,#rank .credit')].map(x=>x.getBoundingClientRect());return a.every((r,i)=>r.left>=0&&r.top>=0&&r.right<=innerWidth&&r.bottom<=innerHeight&&a.every((q,j)=>j<=i||r.right<=q.left||q.right<=r.left||r.bottom<=q.top||q.bottom<=r.top))&&[...document.querySelectorAll('#rank td')].every(x=>x.scrollWidth<=x.clientWidth+1)`)) errors.push('El ranking no entra o se encima en ' + w)
}
if (!await tv.ev(`return seisCostas.back()&&document.activeElement.id==='ranking'`)) errors.push('Atrás no vuelve del ranking')
if (await tv.ev(`return !!document.querySelector('#awake')`)) errors.push('El menú impide que la TV descanse')
// El fondo del menú va y vuelve en bucle. Si el navegador bloquea el sonido, el mismo video se intenta dos veces: cuenta una. Se acelera: el descanso dura 1 s y los videos corren a 8x.
const fast = await page(base + '/tv', 960, 540, false, `const st=setTimeout;window.setTimeout=(f,t,...a)=>st(f,t===20000?1000:t,...a);const pl=HTMLMediaElement.prototype.play;HTMLMediaElement.prototype.play=function(){this.playbackRate=8;const c=window.clips??=[],s=this.src.split('/').pop();if(c.at(-1)!==s)c.push(s);return pl.call(this)}`)
await fast.until(`window.clips?.length>=5`, 'bucle del fondo', 250)
if (await fast.ev(`return clips.slice(0,5).join()`) !== 'bienvenida.mp4,regreso.mp4,bienvenida.mp4,regreso.mp4,bienvenida.mp4') errors.push('El fondo no va y vuelve: ' + await fast.ev(`return clips.join()`))
if (await fast.ev(`return ${hidden}||document.querySelectorAll('#scene video').length>2`)) errors.push('El bucle tapa el menú o acumula videos')
await fast.ev(`document.querySelector('#new').click()`); await fast.until(`document.querySelector('.url')`, 'sala desde el bucle'); await sleep(1500)
if (await fast.ev(`return document.querySelectorAll('#scene video').length`)) errors.push('El bucle sigue en la sala')
await fast.click('Volver'); await fast.until(`document.querySelector('#end0')`, 'menú'); await fast.click('Terminar'); await fast.click('Sí, terminar'); await fast.until(`!document.querySelector('#end0')&&document.querySelector('#new')`, 'menú limpio')
await fast.cdp('Page.close')
// Instrucciones: se llega desde el menú, las flechas avanzan y al volver no se repite el video.
await tv.click('Cómo se juega'); await tv.until(`document.querySelectorAll('.rules section').length>10&&document.activeElement.textContent==='Volver'`, 'instrucciones'); await tv.shot('tv-instrucciones')
await tv.cdp('Input.dispatchKeyEvent', { type: 'keyDown', key: 'ArrowDown', code: 'ArrowDown', windowsVirtualKeyCode: 40 }); await sleep(700)
if (!await tv.ev(`return scrollY>100||document.documentElement.scrollHeight<=innerHeight`)) errors.push('Las flechas no avanzan en las instrucciones')
await tv.ev(`document.querySelector('a.button').click()`)
await tv.until(`location.pathname==='/tv'&&document.querySelector('#new')&&!${hidden}`, 'menú sin repetir la bienvenida')
await moving('las instrucciones')
// Terminar una partida guardada desde el menú: pide confirmación, con el foco en la opción segura.
await tv.click('Crear sala'); await tv.until(`document.querySelector('.url')`, 'sala'); await tv.click('Volver')
await tv.until(`document.querySelector('#end0')`, 'terminar en el menú')
for (const [key, id] of [['ArrowDown', 'new'], ['ArrowRight', 'ranking'], ['ArrowRight', 'help'], ['ArrowRight', 'get'], ['ArrowLeft', 'end0'], ['ArrowDown', 'help'], ['ArrowUp', 'g'], ['ArrowRight', 'end0'], ['ArrowLeft', 'g']]) {
  await tv.cdp('Input.dispatchKeyEvent', { type: 'keyDown', key, code: key })
  if (!await tv.ev(`return document.activeElement.id.startsWith('${id}')`)) errors.push(`En el menú, ${key} no lleva a ${id}`)
}
 await tv.shot('tv-menu-guardada'); if (!await getFree()) errors.push('El enlace de la app tapa el menú'); await tv.click('Terminar')
await tv.until(`document.activeElement.id==='keep'`, 'confirmación'); await tv.shot('tv-terminar-menu'); await tv.click('No, volver')
await tv.until(`document.querySelector('#end0')`, 'volver sin terminar'); await tv.click('Terminar'); await tv.click('Sí, terminar')
await tv.until(`document.querySelector('#new')&&!document.querySelector('#end0')`, 'menú sin la partida terminada')
// Otra TV en el menú ve la sala nueva sin recargar ni perder el foco, y puede unirse o crear otra sin cerrar la primera.
const tv2 = await page(base + '/tv#menu', 960, 540, false, `window.said=[];window.SeisCostasApp={postMessage:m=>said.push(m)}`); await tv2.until(`document.activeElement.id==='new'`, 'menú de la segunda TV')
if (await tv2.ev(`return seisCostas.back()`) !== false) errors.push('En el menú, Atrás no deja cerrar la app')
const room = t => t.ev(`return document.querySelector('.url').textContent`), press = async (t, key) => { await t.cdp('Input.dispatchKeyEvent', { type: 'keyDown', key, code: key }); await sleep(30) }
await tv.click('Crear sala'); await tv.until(`document.querySelector('.url')`, 'sala compartida')
await tv2.until(`/Unirse/.test(document.querySelector('.resume')?.textContent)`, 'Unirse sin recargar'); await tv2.shot('tv-unirse')
if (!await tv2.ev(`return document.activeElement.id==='new'`)) errors.push('La sala de otra TV movió el foco del menú')
await tv2.ev(`document.querySelector('#end0').click()`); await sleep(100)
if (!await tv2.ev(`return document.activeElement.id==='keep'&&seisCostas.back()&&!!document.querySelector('#end0')`)) errors.push('Atrás no cancela la pregunta')
await tv2.click('Unirse'); await tv2.until(`document.querySelector('.url')`, 'unirse')
const firstRoom = await room(tv)
if (firstRoom !== await room(tv2)) errors.push('La segunda TV entró a otra sala')
if (!await tv2.ev(`return document.querySelector('.lobby h1').textContent==='Sala '+document.querySelector('.url').textContent.split('/').pop()`)) errors.push('La sala no muestra su código')
if (!await tv2.ev(`return seisCostas.back()`)) errors.push('Atrás no vuelve de la sala')
await tv2.until(`document.querySelector('#new')`, 'menú con Atrás'); await tv2.click('Crear sala'); await tv2.until(`document.querySelector('.url')`, 'segunda sala a la vez')
const secondRoom = await room(tv2)
await sleep(300); if (secondRoom === firstRoom || await room(tv) !== firstRoom) errors.push('Crear una sala cerró o repitió la otra')
// El mismo celular pasa de una sala a otra y al volver recupera su asiento.
const roamer = await page(base + '/', 390, 844, true), visitRoom = async (url, first) => {
  await roamer.cdp('Page.navigate', { url: base + new URL(url).pathname })
  if (first) { await roamer.until(`document.querySelector('#guest')`, 'entrar a la sala'); await roamer.ev(`document.querySelector('#name').value='Nómade'`); await roamer.click('Jugar como invitado') }
  await roamer.until(`document.querySelector('.hand')`, 'mano en la sala')
}
await visitRoom(firstRoom, true); await visitRoom(secondRoom, true); await visitRoom(firstRoom, false)
await tv.until(`[...document.querySelectorAll('.lobby .row')].filter(x=>x.querySelector('span')?.textContent==='Nómade').map(x=>x.querySelector('small').textContent).join()==='conectado'`, 'volver al asiento de la primera sala')
// Con más de tres salas, el menú ofrece la lista completa: entra en pantalla y se recorre con las flechas.
for (let i = 0; i < 6; i++) { await tv2.ev(`return seisCostas.back()`); await tv2.until(`document.querySelector('#new')`, 'menú'); await tv2.click('Crear sala'); await tv2.until(`document.querySelector('.url')`, 'más salas') }
await tv2.ev(`return seisCostas.back()`); await tv2.until(`/Ver las 8 salas/.test(document.querySelector('#rooms')?.textContent)`, 'ver todas')
const fits = `return [...document.querySelectorAll('.join h1,.join header p,.menu>button,.menu>.resume,.menu>.rooms')].every(x=>{const r=x.getBoundingClientRect();return r.left>=0&&r.top>=0&&r.right<=innerWidth&&r.bottom<=innerHeight})`
for (const [w, hh] of [[1280, 720], [960, 540]]) {
  await tv2.cdp('Emulation.setDeviceMetricsOverride', { width: w, height: hh, deviceScaleFactor: 1, mobile: false }); await sleep(150); await tv2.shot('tv-menu-salas-' + w)
  if (!await tv2.ev(fits)) errors.push('El menú con muchas salas no entra en ' + w)
}
await tv2.ev(`document.querySelector('#rooms').click()`); await sleep(150); await tv2.shot('tv-salas')
if (!await tv2.ev(fits)) errors.push('La lista de salas no entra')
await tv2.ev(`document.querySelector('.rooms button').focus()`)
for (let i = 1; i < 8; i++) { await press(tv2, 'ArrowDown'); if (!await tv2.ev(`return document.activeElement===document.querySelectorAll('.rooms .resume')[${i}].firstChild`)) { errors.push(`La flecha no llega a la sala ${i + 1}`); break } }
await press(tv2, 'ArrowDown'); if (!await tv2.ev(`return document.activeElement.id==='back'`)) errors.push('La flecha no llega a Volver en la lista de salas')
await tv2.ev(`document.querySelector('#end7').click()`); await tv2.until(`document.activeElement.id==='keep'`, 'terminar desde la lista')
if (!await tv2.ev(`return seisCostas.back()&&!!document.querySelector('.rooms')&&seisCostas.back()&&document.activeElement.id==='rooms'`)) errors.push('Atrás no deshace de a un paso en la lista de salas')
await tv2.cdp('Page.close')
// Si la TV cierra la sala, el celular lo dice y ofrece entrar a otra.
await tv.click('Volver'); await tv.until(`document.querySelector('#end0')`, 'menú')
for (let i = 8; i > 0; i--) { await tv.until(`document.querySelector('#end0')`, 'sala sobrante'); await tv.ev(`document.querySelector('#end0').click()`); await tv.click('Sí, terminar'); await tv.until(i > 1 ? `document.querySelector('#end0')` : `document.querySelector('#new')&&!document.querySelector('#end0')`, 'menú') }
await roamer.until(`/ya se cerró/.test(document.querySelector('.error')?.textContent)&&document.querySelector('#code')`, 'aviso de sala cerrada en el celular'); await roamer.shot('celular-sala-cerrada')
// Quien abre el enlace de una sala que ya no existe o sin lugar tampoco queda trabado: aparece el campo para escribir otro código.
await roamer.ev(`localStorage.clear()`)
for (const [path, notice, kept] of [['/j/ZZZZZZ', 'ya se cerró', ''], [new URL(firstRoom).pathname, 'ya empezó o está completa', firstRoom.slice(-6)]]) {
  await roamer.cdp('Page.navigate', { url: base + path }); await roamer.until(`location.pathname==='${path}'&&document.querySelector('#name')&&!document.querySelector('#code')`, 'enlace de una sala cerrada')
  await roamer.ev(`document.querySelector('#name').value='Nómade';document.querySelector('form').requestSubmit()`)
  await roamer.until(`document.querySelector('.error')?.textContent.includes('${notice}')&&document.querySelector('#code')?.value==='${kept}'&&document.querySelector('#name').value==='Nómade'&&location.pathname==='/'`, 'campo para otro código')
}
await roamer.cdp('Page.close')
// Un invitado entra en un solo toque, sin confirmar nada, en el celular más chico.
await tv.click('Crear sala'); await tv.until(`document.querySelector('.url')`, 'sala del invitado')
const guest = await page(base + new URL(await tv.ev(`return document.querySelector('.url').textContent`)).pathname, 320, 568, true)
await guest.until(`document.querySelector('#guest')`, 'jugar como invitado')
await guest.ev(`document.querySelector('#name').value='Invitada'`); await guest.click('Jugar como invitado'); await guest.until(`document.querySelector('.hand')`, 'mano del invitado')
// Robot de cada jugador: con dos personas se enciende y se apaga; los bots fijos lo muestran sin poder tocarlo.
const post = async (path, body) => (await fetch(base + path, { method: 'POST', body: JSON.stringify(body), headers: { 'content-type': 'application/json' } })).json()
const joinCode = (await tv.ev(`return document.querySelector('.url').textContent`)).split('/').pop(), other = await post('/api/join', { joinCode, name: 'Otra' })
const ws2 = new WebSocket(base.replace('http', 'ws') + '/ws'); ws2.onopen = () => ws2.send(JSON.stringify({ v: 1, type: 'hello', gameId: other.gameId, role: 'PLAYER', token: other.playerToken }))
// Chat: lo escribe un celular, lo ven los demás y la TV. Un mensaje ajeno no borra lo que se está escribiendo.
await new Promise(r => { const t = setInterval(() => { if (ws2.readyState === 1) { clearInterval(t); r() } }, 20) })
const say2 = text => ws2.send(JSON.stringify({ v: 1, type: 'command', gameId: other.gameId, cmdId: 'chat' + text.length, action: { type: 'CHAT', text } }))
await sleep(200); say2('<i>¿Arrancamos?</i>')
await guest.until(`document.querySelector('#chat.main')?.textContent==='Chat 1'&&/^Otra: <i>¿Arrancamos/.test(document.querySelector('#toast.on')?.textContent)`, 'aviso de mensaje nuevo'); await guest.shot('celular-chat-aviso')
if (!await guest.ev(`return document.documentElement.scrollWidth<=320&&[...document.querySelectorAll('nav button')].every(b=>b.scrollWidth<=b.clientWidth)`)) errors.push('Los botones de abajo no entran en 320')
await guest.ev(`document.querySelector('#chat').click()`); await guest.until(`document.querySelector('.chat:not([hidden]) .talk li span')?.textContent==='<i>¿Arrancamos?</i>'&&document.activeElement.id==='say'&&!document.querySelector('#chat.main')&&!document.querySelector('#toast.on')`, 'chat abierto')
await guest.ev(`window.sayNode=document.querySelector('#say');sayNode.value='a medio escribir'`); say2('Dale'); await guest.until(`document.querySelectorAll('.talk li').length===2`, 'segundo mensaje')
if (!await guest.ev(`return document.activeElement===sayNode&&sayNode.value==='a medio escribir'`)) errors.push('Un mensaje ajeno interrumpe lo que se escribe')
await guest.ev(`sayNode.value='${'Listo, entro con todo. '.repeat(6).slice(0, 119)}!';document.querySelector('.chat form').requestSubmit()`); await guest.until(`document.querySelector('.talk .mine')&&sayNode.value===''`, 'mensaje propio'); await guest.shot('celular-chat')
await tv.until(`document.querySelectorAll('.lobby .says li').length===2`, 'chat en la sala de la TV')
for (const [w, hh] of [[960, 540], [1280, 720], [1920, 1080]]) {
  await tv.cdp('Emulation.setDeviceMetricsOverride', { width: w, height: hh, deviceScaleFactor: 1, mobile: false }); await sleep(120); await tv.shot('tv-chat-sala-' + w)
  if (!await tv.ev(`const a=document.querySelector('.says').getBoundingClientRect();return a.bottom<=innerHeight&&a.right<=innerWidth&&[...document.querySelectorAll('.lobby button,.lobby .row>*,.lobby h1,.qr,.url')].every(x=>{const r=x.getBoundingClientRect();return r.right<=a.left||r.bottom<=a.top||r.left>=a.right||r.top>=a.bottom})`)) errors.push('El chat tapa algo de la sala en ' + w)
}
await guest.ev(`document.querySelector('.chat .close').click()`); if (!await guest.ev(`return document.querySelector('.chat').hidden`)) errors.push('El chat no se cierra')
for (const i of [2, 3]) { await tv.until(`document.querySelector('#bot${i}')`, 'bot'); await tv.ev(`document.querySelector('#bot${i}').click()`) }
await tv.until(`document.querySelector('#start:not([disabled])')`, 'empezar con dos'); await tv.click('Empezar'); await tv.until(`document.querySelector('#robot0')`, 'robot')
await pause('pausa con robots'); await tv.click('Ver la mesa')
if (!await tv.ev(`return document.querySelectorAll('button.robot').length===2&&document.querySelectorAll('span.robot.on').length===2&&!document.querySelector('#seats')`)) errors.push('Los robots no coinciden con los asientos')
await tv.ev(`const b=document.querySelector('#robot0');b.focus();b.click()`); await tv.until(`document.querySelector('#robot0.on[aria-pressed=true]')&&document.activeElement.id==='robot0'&&document.querySelector('#robot1').disabled`, 'robot encendido')
if (!await tv.ev(`return [...document.querySelectorAll('.robot')].every(x=>getComputedStyle(x.querySelector('path')).stroke!==getComputedStyle(x.classList.contains('on')?x:x.closest('.player')).backgroundColor)`)) errors.push('El dibujo del robot no se distingue del fondo')
await guest.until(`/Un bot está jugando por vos|pausa/.test(document.querySelector('.status').textContent)`, 'aviso en el celular')
say2('En la partida también se escribe, hasta ciento veinte letras, y se tiene que leer entero en la TV sin tapar nada.'); await tv.until(`[...document.querySelectorAll('.table aside .says li')].some(x=>/sin tapar nada/.test(x.textContent))`, 'chat durante la partida')
for (const [w, hh] of [[960, 540], [1280, 720], [1920, 1080]]) {
  await tv.cdp('Emulation.setDeviceMetricsOverride', { width: w, height: hh, deviceScaleFactor: 1, mobile: false }); await sleep(150); await tv.shot('tv-robots-' + w)
  if (!await tv.ev(`const a=document.querySelector('.talks .says'),r=a.getBoundingClientRect(),f=a.firstChild.getBoundingClientRect(),l=document.querySelector('.plays .log').getBoundingClientRect(),g=document.querySelector('.plays .log li')?.getBoundingClientRect();return /sin tapar nada/.test(a.firstChild.textContent)&&f.top>=r.top-1&&f.bottom<=r.bottom+1&&(!g||g.bottom<=l.bottom+1)&&r.bottom<=innerHeight&&[...a.children].every(x=>{const q=x.getBoundingClientRect();return q.left>=r.right-1||q.bottom<=r.bottom+1})`)) errors.push('El chat no entra en ' + w)
  if (!await tv.ev(`const b=document.querySelector('#options').getBoundingClientRect(),st=document.querySelector('.status').getBoundingClientRect();return b.top>=0&&b.right<=innerWidth&&st.right<=b.left&&b.bottom<=document.querySelector('.player').getBoundingClientRect().top&&new Set([...document.querySelectorAll('.player')].map(x=>Math.round(x.getBoundingClientRect().height))).size===1&&[...document.querySelectorAll('.player')].every(p=>{const q=p.getBoundingClientRect(),r=p.querySelector('.robot').getBoundingClientRect(),s=p.querySelector('strong').getBoundingClientRect(),t=p.querySelector('.who').getBoundingClientRect();return r.top>=q.top&&r.bottom<=q.bottom&&r.right<=s.left&&t.right<=r.left&&s.right<=q.right})`)) errors.push('Los robots o los botones no entran en ' + w)
}
await tv.ev(`document.querySelector('#robot0').click()`); await tv.until(`document.querySelector('#robot0[aria-pressed=false]')&&!document.querySelector('#robot1').disabled`, 'robot apagado')
ws2.close(); await tv.until(`document.querySelector('#robot0').disabled`, 'el último celular no se puede reemplazar')
await tv.ev(`document.querySelector('#options').click()`); await tv.click('Salir al menú'); await tv.until(`document.querySelector('#end0')`, 'menú'); await tv.click('Terminar'); await tv.click('Sí, terminar'); await tv.until(`document.querySelector('#new')&&!document.querySelector('#end0')`, 'menú')
await tv.click('Crear sala')
await tv.until(`document.querySelector('.url')`, 'lobby')
const url = await tv.ev(`return document.querySelector('.url').textContent`)
const ph = await page(base + new URL(url).pathname, 390, 844, true)
await ph.until(`document.querySelector('#name')`, 'entrar'); await ph.shot('celular-entrar')
await ph.ev(`document.querySelector('a.button').click()`); await ph.until(`document.querySelector('.rules')`, 'instrucciones en el celular'); await ph.shot('celular-instrucciones')
if (await ph.ev(`return document.documentElement.scrollWidth`) > 390) errors.push('Las instrucciones se desbordan en el celular')
await ph.ev(`document.querySelector('a.button').click()`); await ph.until(`document.querySelector('#name')`, 'volver a entrar')
await ph.ev(`document.querySelector('#name').value='<b>Ana</b>';document.querySelector('form').requestSubmit()`)
await ph.until(`document.querySelector('#confirm')`, 'confirmar nombre nuevo'); await ph.shot('celular-confirmar')
if (!await ph.ev(`return document.querySelector('#confirm p').textContent.startsWith('«<b>Ana</b>» es un nombre nuevo')&&document.documentElement.scrollWidth<=390`)) errors.push('La confirmación del nombre está mal')
await ph.click('Usar otro nombre'); await ph.until(`document.querySelector('#name')?.value==='<b>Ana</b>'`, 'volver conserva lo escrito')
await ph.ev(`document.querySelector('form').requestSubmit()`); await ph.until(`document.querySelector('#confirm')`, 'confirmar otra vez'); await ph.click('Sí, crear perfil')
await ph.until(`document.querySelector('.hand')`, 'mano')
// Otro celular no puede usar un nombre que ya está sentado.
await guest.cdp('Page.navigate', { url: base + '/instrucciones' }); await guest.until(`document.querySelector('.rules')`, 'instrucciones')
const seat = await guest.ev(`const k=[localStorage['seis-costas'],localStorage.asientos];localStorage.removeItem('seis-costas');localStorage.removeItem('asientos');return k`) // comparte el almacenamiento con el otro celular: se aparta y se repone
await guest.cdp('Page.navigate', { url: base + new URL(url).pathname }); await guest.until(`document.querySelector('#name')`, 'entrar')
await guest.ev(`document.querySelector('#name').value='<b>ANA</b>';document.querySelector('form').requestSubmit()`)
await guest.until(`document.querySelector('.error').textContent.startsWith('Ese nombre ya está')`, 'nombre ocupado'); await guest.shot('celular-ocupado')
if (await guest.ev(`return document.documentElement.scrollWidth>320`)) errors.push('El ingreso se desborda en 320')
await guest.ev(`[localStorage['seis-costas'],localStorage.asientos]=${JSON.stringify(seat)}`)
await guest.cdp('Page.close')
for (const no of ['403 (Forbidden)', ...Array(4).fill('409 (Conflict)')]) { const k = errors.findIndex(e => e.includes(no) && /\/api\/join ·/.test(e)); if (k < 0) errors.push('Faltó un rechazo esperado al entrar'); else errors.splice(k, 1) }
await tv.shot('tv-lobby'); if (await tv.ev(`return document.body.matches('.welcome,.intro')||!!document.querySelector('#scene video')`)) errors.push('La bienvenida sigue puesta en la sala')
for (const i of [1, 2, 3]) { await tv.until(`document.querySelector('#bot${i}')`, 'bot'); await tv.ev(`document.querySelector('#bot${i}').click()`) }
await tv.until(`document.querySelector('#start:not([disabled])')`, 'empezar'); await tv.click('Empezar')

const watchFx = p => p.ev(`window.fxSeen=new Set();new MutationObserver(l=>l.forEach(m=>m.addedNodes.forEach(n=>fxSeen.add(n.className.split(' ')[0])))).observe(document.querySelector('#fx'),{childList:true})`)
const fxSeen = { tv: new Set(), celular: new Set() }, noteFx = async () => { for (const [k, p] of [['tv', tv], ['celular', ph]]) for (const x of await p.ev(`return [...(window.fxSeen??[])]`)) fxSeen[k].add(x) }
await watchFx(tv); await watchFx(ph)
const fxShot = new Set(), snapFx = async () => { for (const [k, p] of [['tv', tv], ['celular', ph]]) for (const c of ['roll', 'fly', 'banner']) if (!fxShot.has(k + c) && await p.ev(`return !!document.querySelector('#fx .${c}')`)) { fxShot.add(k + c); await sleep(c === 'roll' ? 950 : 250); await p.shot(`fx-${k}-${c}`) } }
const seen = new Set(), snap = async k => { if (!seen.has(k)) { seen.add(k); await ph.shot('celular-' + k) } }
const touch = async () => {
  const p = await ph.ev(`const t=[...document.querySelectorAll('.target')];if(!t.length)return null;const v=t.filter(x=>!x.classList.contains('edge')),q=(v.length?v:t),r=q[Math.floor(Math.random()*q.length)].getBoundingClientRect();return [r.x+r.width/2,r.y+r.height/2]`)
  if (!p) return false
  for (const type of ['mousePressed', 'mouseReleased']) await ph.cdp('Input.dispatchMouseEvent', { type, x: p[0], y: p[1], button: 'left', clickCount: 1 })
  return ph.ev(`return !!document.querySelector('.target.on')`)
}
const reasons = new Set()
let reloaded = false, wide = 0, offered = false
const stop = Date.now() + 60_000
while (Date.now() < stop) {
  const st = await ph.ev(`return {s:document.querySelector('.status')?.textContent??'',sheet:document.querySelector('.sheet h2')?.textContent,w:document.documentElement.scrollWidth,offer:!!document.querySelector('.offer')}`)
  wide = Math.max(wide, st.w)
  const buy = await ph.ev(`const b=document.querySelector('.buy');return b&&{off:b.disabled,why:b.querySelector('small')?.textContent??''}`)
  if (buy) { if (buy.off !== !!buy.why) errors.push('Comprar carta sin motivo coherente: ' + JSON.stringify(buy)); reasons.add(buy.why.replace(/^Te falta.*/, 'Te falta…') || 'habilitado'); await snap('comprar') }
  if (/Gan/.test(st.s)) break
  await snapFx()
  if (st.sheet?.startsWith('Descartar')) {
    await snap('descarte'); await ph.ev(`const b=[...document.querySelectorAll('.step button[aria-label^=Agregar]:not([disabled])')];b[Math.floor(Math.random()*b.length)]?.click()`); await ph.click('Descartar')
  } else if (st.sheet?.startsWith('Robar')) { await snap('robar'); await ph.ev(`document.querySelector('.sheet button.row').click()`) }
  else if (st.offer) { await snap('oferta'); await ph.click('Aceptar') || await ph.click('Rechazar') || await ph.click('Cancelar oferta') }
  else if (/intercambiar/.test(st.s) && !offered && await ph.click('Proponer')) {
    offered = true
    await ph.ev(`document.querySelector('.steps button[aria-label^=Agregar]:not([disabled])').click()`)
    await ph.ev(`[...document.querySelectorAll('.steps')][1].querySelector('button[aria-label^=Agregar]:not([disabled])').click()`)
    if (!await ph.ev(`const hand=[...document.querySelectorAll('.hand b')].map(b=>'Tenés '+b.textContent),s=[...document.querySelectorAll('.step small')].map(x=>x.textContent);return s.length===10&&s.every((t,i)=>t===hand[i%5])`)) errors.push('Las cantidades de Proponer no coinciden con la mano')
    await snap('proponer'); 
    const foot = await ph.ev(`const f=document.querySelector('.foot'),b=f.querySelector('.main'),r=b.getBoundingClientRect();return {text:f.querySelector('p').textContent,ok:Math.abs(f.getBoundingClientRect().bottom-innerHeight)<2&&!b.disabled&&r.top>0&&r.bottom<=innerHeight&&document.elementFromPoint(r.x+r.width/2,r.y+r.height/2)===b}`)
    if (!foot.ok || !/^Das 1 .+, pedís 1 .+ · a toda la mesa$/.test(foot.text)) errors.push('El pie de Proponer no está visible o completo: ' + JSON.stringify(foot))
    await ph.ev(`document.querySelector('.foot .main').click()`)
  } else if (await touch()) { await snap(/refugio/.test(st.s) ? 'fundar' : /Bruma/.test(st.s) ? 'bruma' : 'construir'); await ph.ev(`document.querySelector('.actions .main')?.click()`) }
  else if (!(await ph.click('Tirar los dados') || await ph.click('Ir a construir') || await ph.click('Comprar carta') || await ph.click('Terminar turno')) && !reloaded && /Juega/.test(st.s) && seen.size >= 3) {
    reloaded = true; await tv.shot('tv-partida')
    for (const [w, hh] of [[1920, 1080], [1440, 780], [1280, 720], [960, 540]]) {
      await tv.cdp('Emulation.setDeviceMetricsOverride', { width: w, height: hh, deviceScaleFactor: 1, mobile: false }); await sleep(120)
      const g = await tv.ev(`const u=document.querySelector('.plays .log').getBoundingClientRect(),v=[...document.querySelectorAll('.plays li')].map(x=>x.getBoundingClientRect()).filter(r=>r.left<u.right-1),b=document.querySelector('.plays').getBoundingClientRect();return {rows:v.length,cut:v.filter(r=>r.bottom>u.bottom+1).length,ok:b.bottom<=innerHeight}`)
      if (g.rows < 6 || g.cut || !g.ok) errors.push(`Jugadas mal acomodadas en ${w}x${hh}: ${JSON.stringify(g)}`)
      if (w === 1440) await tv.shot('tv-baja')
      if (w === 960) { // hay TV que informan este tamaño y además fuerzan un modo oscuro que invierte los colores claros
        const fx = show => tv.ev(`document.querySelector('#fx').style.visibility='${show ? '' : 'hidden'}'`)
        await fx(false) // un video a pantalla completa taparía la medalla y cambiaría entre una captura y la otra
        await tv.shot('tv-960')
        const clip = await tv.ev(`const r=document.querySelector('[data-a="COAST_GUARD"] .medal').getBoundingClientRect();return {x:Math.round(r.x+r.width*.33),y:Math.round(r.y+r.height*.28),width:3,height:3,scale:1}`) // una zona lisa: los bordes varían un poco entre capturas
        const photo = async on => { await tv.cdp('Emulation.setAutoDarkModeOverride', on ? { enabled: true } : {}); await sleep(200); return (await tv.cdp('Page.captureScreenshot', { clip })).data }
        let same = false; for (let i = 0; i < 4 && !same; i++) same = await photo(true) === await photo(false) // una animación puede pasar por encima
        if (!same) errors.push('El modo oscuro automático cambia los colores')
        await fx(true)
      }
    }
    await tv.cdp('Emulation.setDeviceMetricsOverride', { width: 1920, height: 1080, deviceScaleFactor: 1, mobile: false }); await ph.click('Mesa'); await ph.shot('celular-mesa'); await ph.click('Ayuda'); await ph.shot('celular-ayuda'); await ph.click('Costos'); await ph.shot('celular-costos')
    if (await ph.ev(`return document.querySelectorAll('.sheet .cost').length`) !== 4) errors.push('Faltan costos en el celular')
    if (await tv.ev(`return !!document.querySelector('.cost')`)) errors.push('La TV muestra los costos')
    if (await tv.ev(`const v=document.querySelector('#awake'),r=v?.getBoundingClientRect();return !v||v.paused||!v.currentTime||r.width*r.height<innerWidth*innerHeight*.9`)) errors.push('Nada evita el protector de pantalla de la TV')
    if (await tv.ev(`return document.querySelectorAll('.map .award').length`) !== 2) errors.push('Faltan los logros en la TV')
    await noteFx(); await ph.cdp('Page.reload'); await ph.until(`document.querySelector('.hand')`, 'mano tras recargar'); await watchFx(ph)
  }
  await sleep(25)
}
const status = await tv.ev(`return document.querySelector('.status').textContent`)
await tv.shot('tv-final'); await ph.shot('celular-final')
const problems = [...new Set(errors)]
await noteFx() // el celular festeja enseguida; la TV, cuando termina el video del ganador
await tv.until(`!document.querySelector('#fx .clip')&&document.querySelector('#fx .bit')`, 'festejo en la TV después del video', 220)
if (await tv.ev(`return !!document.querySelector('.final')`)) problems.push('El panel del final no espera al festejo')
await noteFx()
for (const [k, p] of [['tv', tv], ['celular', ph]]) {
  for (const c of ['roll', 'fly', 'banner', 'bit', ...(k === 'celular' ? ['plus'] : [])]) if (!fxSeen[k].has(c)) problems.push(`No se vio la animación ${c} en ${k}`)
  let left; for (let i = 0; i < 33 && (left = await p.ev(`return [...document.querySelectorAll('#fx > *')].map(x=>x.className).join()`)); i++) await sleep(300)
  if (left) problems.push(`Quedaron restos de animaciones en ${k}: ${left}`)
}
if (!/Ganó/.test(status)) problems.push('La partida no terminó: ' + status)
if (await ph.ev(`return /\\[object|null|undefined|NaN/.test(document.body.innerText)`)) problems.push('Texto interno visible en el celular')
if (wide > 390) problems.push(`El celular se desborda a lo ancho: ${wide}px`)
if (!reasons.size) problems.push('Nunca apareció Comprar carta')
if (!reloaded) problems.push('No se probó la recarga')
if (await tv.ev(`return !!document.querySelector('.player b b')`)) problems.push('El nombre se interpretó como HTML')
// Casilleros de la mano: se simulan un cobro y un robo, que en una partida al azar pueden no darse.
await ph.ev(`import('/assets/fx.js').then(m=>window.fxm=m)`); await ph.until('window.fxm', 'fx.js')
for (const reduced of [false, true]) {
  await ph.cdp('Emulation.setEmulatedMedia', { features: [{ name: 'prefers-reduced-motion', value: reduced ? 'reduce' : 'no-preference' }] })
  for (const [id, before, after, log] of [['recibir', 0, 2, []], ['robo', 2, 1, [{ turn: 5, kind: 'STEAL', actor: 1, target: 0, amount: 1, resources: { CORAL: 1 } }]]]) {
    await ph.ev(`const v=(n,log)=>({playerId:0,hand:{CORAL:n},cards:[],totalPoints:2,public:{phase:'TRADE',turn:5,activePlayerId:1,dice:[],log,players:[{name:'Ana'},{name:'Marea'}],board:{hexes:[],vertices:[],edges:[],mistHexId:0}}});fxm.play(v(${before},[]),v(${after},${JSON.stringify(log)}))`)
    await sleep(id === 'recibir' ? 950 : 350)
    if (!await ph.ev(`return document.querySelector('[data-r=CORAL]').getAnimations().some(a=>a.id==='${id}'&&a.playState==='running'&&a.effect.getComputedTiming().progress!=null)`)) problems.push(`El casillero no se anima al ${id}${reduced ? ' con movimiento reducido' : ''}`)
    if (!reduced) await ph.shot('casillero-' + id)
    if (id === 'robo' && !await ph.ev(`return /Marea te robó 1 coral/.test(document.querySelector('#fx').textContent)`)) problems.push('Falta el aviso de robo')
    await sleep(2600)
  }
}
// Clip del faro en la TV: se ve, se va solo, una tecla lo saltea sin apretar nada y cada jugador tiene el suyo.
await tv.ev(`import('/assets/fx.js').then(m=>window.fxm=m)`); await tv.until('window.fxm', 'fx.js en la TV')
const built = owner => tv.ev(`const v=b=>({phase:'BUILD',turn:5,activePlayerId:${owner},dice:[],log:[],players:['Ana','Marea','Coral','Bruno'].map((name,id)=>({id,name,publicPoints:2})),board:{hexes:[],vertices:[{id:0,x:0,y:0,owner:${owner},building:b}],edges:[],mistHexId:0}});fxm.play(v('SHELTER'),v('LIGHTHOUSE'));return !!document.querySelector('#fx .clip')`)
for (const p of [1, 2, 3]) { await built(p); await tv.until(`document.querySelector('#fx .clip.on video')?.currentTime>.1`, 'clip del faro del jugador ' + p); await tv.ev('fxm.dropClip()') }
if (!await built(0)) problems.push('No se abre el clip del faro')
await tv.until(`document.querySelector('#fx .clip.on video')?.currentTime>1.6`, 'clip del faro'); await tv.shot('tv-clip-faro')
if (!await tv.ev(`const r=document.querySelector('.clip').getBoundingClientRect();return getComputedStyle(document.querySelector('.clip')).opacity==='1'&&r.width===innerWidth&&r.height===innerHeight&&/Ana construyó un faro/.test(document.querySelector('.clip').textContent)`)) problems.push('El clip del faro no se ve, no ocupa la pantalla o no nombra al jugador')
await tv.until(`!document.querySelector('#fx .clip')`, 'fin del clip')
await built(0); await tv.until(`document.querySelector('#fx .clip.on')`, 'clip para saltear')
await tv.ev(`window.pressed=0;addEventListener('click',()=>pressed++,{once:true})`)
for (const type of ['keyDown', 'keyUp']) await tv.cdp('Input.dispatchKeyEvent', { type, key: 'Enter', code: 'Enter', windowsVirtualKeyCode: 13, text: type === 'keyDown' ? '\r' : undefined })
if (await tv.ev(`return !!document.querySelector('#fx .clip')||pressed>0`)) problems.push('La tecla no saltea el clip o aprieta un botón')
// Pasarela: el clip de cada jugador; si enseguida hay un faro, le cede el lugar.
const bridged = p => tv.ev(`const v=o=>({phase:'BUILD',turn:5,activePlayerId:${p},dice:[],log:[],players:['Ana','Marea','Coral','Bruno'].map((name,id)=>({id,name,publicPoints:2})),board:{hexes:[],vertices:[],edges:[{id:0,owner:o}],mistHexId:0}});fxm.play(v(null),v(${p}))`)
for (const p of [0, 1, 2, 3]) {
  await bridged(p); await tv.until(`document.querySelector('#fx .clip.on video')?.currentTime>${p ? .1 : 2}&&/construyó una pasarela/.test(document.querySelector('#fx .clip').textContent)`, 'clip de la pasarela del jugador ' + p)
  if (!p) await tv.shot('tv-clip-pasarela')
  if (p < 3) await tv.ev('fxm.dropClip()')
}
await built(0); await tv.until(`document.querySelectorAll('#fx .clip').length===1&&/construyó un faro/.test(document.querySelector('#fx .clip.on')?.textContent)`, 'faro por encima de la pasarela'); await tv.ev('fxm.dropClip()')
// Refugio: el clip de cada jugador; le gana a la pasarela, no al revés, y le cede el lugar al faro.
const settled = (p, phase = 'BUILD') => tv.ev(`const v=b=>({phase:'${phase}',turn:5,activePlayerId:${p},dice:[],log:[],players:['Ana','Marea','Coral','Bruno'].map((name,id)=>({id,name,publicPoints:2})),board:{hexes:[],vertices:[{id:0,x:0,y:0,owner:b?${p}:null,building:b}],edges:[],mistHexId:0}});fxm.play(v(null),v('SHELTER'))`)
const only = text => `document.querySelectorAll('#fx .clip').length===1&&/${text}/.test(document.querySelector('#fx .clip.on')?.textContent)`
for (const p of [0, 1, 2, 3]) {
  await settled(p); await tv.until(`document.querySelector('#fx .clip.on video')?.currentTime>${p ? .1 : 2}&&/construyó un refugio/.test(document.querySelector('#fx .clip').textContent)`, 'clip del refugio del jugador ' + p)
  if (!p) await tv.shot('tv-clip-refugio')
  await tv.ev('fxm.dropClip()')
}
await settled(1, 'SETUP_SHELTER'); await tv.until(only('Marea fundó un refugio'), 'refugio al fundar'); await tv.ev('fxm.dropClip()')
await bridged(0); await settled(0); await tv.until(only('construyó un refugio'), 'refugio por encima de la pasarela')
await bridged(0); if (!await tv.ev('return ' + only('construyó un refugio'))) problems.push('La pasarela tapa el clip del refugio')
await built(0); await tv.until(only('construyó un faro'), 'faro por encima del refugio'); await tv.ev('fxm.dropClip()')
// Logros: el clip de cada jugador y después su cartel.
for (const [kind, title] of [['GREAT_CROSSING', 'Gran travesía'], ['COAST_GUARD', 'Guardia costera']]) for (const p of [0, 1, 2, 3]) {
  await tv.ev(`const v=log=>({phase:'BUILD',turn:5,activePlayerId:${p},dice:[],log,players:['Ana','Marea','Coral','Bruno'].map((name,id)=>({id,name,publicPoints:2})),board:{hexes:[],vertices:[],edges:[],mistHexId:0}});fxm.play(v([]),v([{turn:5,kind:'${kind}',actor:${p}}]))`)
  await tv.until(`document.querySelector('#fx .clip.on video')?.currentTime>.1&&/ganó la ${title}/.test(document.querySelector('#fx .clip').textContent)`, `clip de ${title} del jugador ${p}`)
  if (p < 3) { await tv.ev('fxm.dropClip()'); continue }
  await tv.until(`document.querySelector('#fx .clip video')?.currentTime>2.6`, 'final del clip de ' + title); await tv.shot('tv-clip-' + kind)
  await tv.until(`!document.querySelector('#fx .clip')&&/${title}/.test(document.querySelector('#fx .banner')?.textContent)`, 'cartel después del clip de ' + title)
  await tv.until(`!document.querySelector('#fx .banner')`, 'fin del cartel')
}
// Vigía: el clip de cada jugador, sin cartel después; le cede el lugar a la Guardia costera que se gana con él.
const logged = (p, ...log) => tv.ev(`const v=log=>({phase:'BUILD',turn:5,activePlayerId:${p},dice:[3,4],log,players:['Ana','Marea','Coral','Bruno'].map((name,id)=>({id,name,publicPoints:2})),board:{hexes:[],vertices:[],edges:[],mistHexId:0}});fxm.play(v([]),v(${JSON.stringify(log.map(e => ({ turn: 5, ...e })))}))`)
for (const p of [0, 1, 2, 3]) {
  await logged(p, { kind: 'PLAY_LOOKOUT', actor: p }); await tv.until(`document.querySelector('#fx .clip.on video')?.currentTime>${p ? .1 : 2}&&/jugó Vigía/.test(document.querySelector('#fx .clip').textContent)`, 'clip del Vigía del jugador ' + p)
  if (!p) { await tv.shot('tv-clip-vigia'); await noClip(); if (await tv.ev(`return !!document.querySelector('#fx .banner')`)) problems.push('El Vigía repite el cartel después del video') } else await tv.ev('fxm.dropClip()')
}
await logged(2, { kind: 'PLAY_LOOKOUT', actor: 2 }, { kind: 'COAST_GUARD', actor: 2 }); await tv.until(only('ganó la Guardia costera'), 'Guardia costera por encima del Vigía'); await tv.ev('fxm.dropClip()')
// Un 7: después de los dados, la Bruma; le cede el lugar a cualquier otro. Las demás cartas siguen con su cartel.
await logged(0, { kind: 'ROLL', actor: 0, amount: 7 }); await tv.until(`document.querySelector('#fx .clip.on video')?.currentTime>2&&/Se mueve la Bruma/.test(document.querySelector('#fx .clip').textContent)`, 'clip de la Bruma'); await tv.shot('tv-clip-bruma')
await bridged(0); await tv.until(only('construyó una pasarela'), 'pasarela por encima de la Bruma'); await tv.ev('fxm.dropClip()')
await logged(0, { kind: 'PLAY_SALVAGE', actor: 0 }); await tv.until(`!document.querySelector('#fx .clip')&&/Naufragio/.test(document.querySelector('#fx .banner')?.textContent)`, 'cartel del Naufragio'); await tv.until(`!document.querySelector('#fx .banner')`, 'fin del cartel')
// Ya se apretó una tecla de verdad: el navegador permite el sonido.
await built(0); await tv.until(`document.querySelector('#fx .clip.on video')?.currentTime>.5`, 'clip con sonido')
if (!await tv.ev(`const v=document.querySelector('#fx .clip video');return !v.muted&&v.volume===1&&v.webkitAudioDecodedByteCount>0`)) problems.push('El clip no suena')
await tv.ev('fxm.dropClip()')
// Victoria: primero el video del ganador, después el cartel; el panel del final espera a los dos. Salteado o terminado, el cartel sale igual.
const wins = p => tv.ev(`const v=(phase,log)=>({phase,turn:5,activePlayerId:${p},dice:[],log,players:['Ana','Marea','Coral','Bruno'].map((name,id)=>({id,name,publicPoints:2})),board:{hexes:[],vertices:[],edges:[],mistHexId:0}});fxm.play(v('BUILD',[]),v('GAME_OVER',[{turn:5,kind:'WIN',actor:${p},amount:10}]))`)
for (const p of [0, 1, 2, 3]) {
  await wins(p); await tv.until(`document.querySelector('#fx .clip.on video')?.currentTime>.1`, 'clip de la victoria del jugador ' + p)
  if (await tv.ev(`return !!document.querySelector('#fx .banner')||!fxm.cheering()`)) problems.push('El cartel del ganador no espera al video')
  if (p < 3) { await tv.ev('fxm.dropClip()'); continue }
  await tv.until(`document.querySelector('#fx .clip.on video')?.currentTime>9`, 'final del clip de la victoria', 200); await tv.shot('tv-clip-victoria')
  await tv.until(`!document.querySelector('#fx .clip')&&/¡Ganó Bruno!/.test(document.querySelector('#fx .banner')?.textContent)&&fxm.cheering()`, 'cartel después del video', 160)
}
await wins(0); await tv.until(`document.querySelector('#fx .clip.on')`, 'clip de la victoria para saltear')
await tv.cdp('Input.dispatchKeyEvent', { type: 'keyDown', key: 'Enter', code: 'Enter', windowsVirtualKeyCode: 13, text: '\r' }); await tv.cdp('Input.dispatchKeyEvent', { type: 'keyUp', key: 'Enter', code: 'Enter', windowsVirtualKeyCode: 13 })
await tv.until(`!document.querySelector('#fx .clip')&&/¡Ganó Ana!/.test(document.querySelector('#fx .banner')?.textContent)`, 'cartel al saltear el video')
await tv.until(`!fxm.cheering()`, 'fin del festejo')
// Final: pasado el festejo quedan el ganador y las dos acciones, con el foco en «Otra partida»; la mesa sigue sin volver a escanear.
await tv.until(`document.querySelector('.final')&&document.activeElement.id==='again'`, 'panel del final')
if (await tv.ev(`return document.querySelector('.final h2').textContent!==document.querySelector('.status').firstChild.textContent`)) problems.push('El panel del final no nombra al ganador')
for (const [w, hh] of [[960, 540], [1280, 720], [1920, 1080]]) {
  await tv.cdp('Emulation.setDeviceMetricsOverride', { width: w, height: hh, deviceScaleFactor: 1, mobile: false }); await sleep(150); await tv.shot('tv-ganador-' + w)
  if (!await tv.ev(`const m=document.querySelector('.map').getBoundingClientRect(),f=document.querySelector('.final').getBoundingClientRect();return f.left>=m.left&&f.right<=m.right&&f.top>=0&&f.bottom<=innerHeight&&[...document.querySelectorAll('.final h2,.final p,.final button')].every(x=>{const r=x.getBoundingClientRect();return r.left>=f.left&&r.right<=f.right&&r.bottom<=f.bottom})&&[...document.querySelectorAll('.map .award')].every(a=>{const r=a.getBoundingClientRect();return r.right<=f.left||r.left>=f.right||r.bottom<=f.top})`)) problems.push('El panel del final no entra o tapa un logro en ' + w)
}
await tv.click('Otra partida'); await tv.until(`document.querySelector('#options')&&!document.querySelector('.final')`, 'otra partida en la TV')
await ph.until(`/refugio|Juega/.test(document.querySelector('.status').textContent)`, 'otra partida en el celular'); await tv.shot('tv-otra'); await ph.shot('celular-otra')
if (await tv.ev(`return document.querySelector('.player .who b').textContent`) !== '<b>Ana</b>') problems.push('Otra partida no conserva los nombres')
await pause('pausa de la otra'); await tv.click('Terminar partida'); await tv.until(`document.activeElement.id==='keep'`, 'confirmar'); await tv.click('Sí, terminar')
await tv.until(`document.querySelector('.final')`, 'final sin ganador')
// Terminar una partida en curso: queda sin ganador en la TV y en el celular, y no se ofrece reanudarla.
await tv.click('Menú'); await tv.until(`document.querySelector('#new')`, 'menú final')
if (await tv.ev(`return !!document.querySelector('#end0')`)) problems.push('El menú ofrece reanudar una partida ganada')
await tv.click('Crear sala'); await tv.until(`document.querySelector('.url')`, 'segunda sala')
// X14: tres bots y ningún celular; el último lugar no se le puede dar a un bot ni se puede empezar.
for (const i of [1, 2, 3]) { await tv.until(`document.querySelector('#bot${i}')`, 'bot'); await tv.ev(`document.querySelector('#bot${i}').click()`) }
await tv.until(`!document.querySelector('[id^=bot]')&&/para un celular/.test(document.body.textContent)&&document.querySelector('#start').disabled`, 'el último lugar para un celular'); await tv.shot('tv-falta-celular')
await ph.cdp('Page.navigate', { url: base + new URL(await tv.ev(`return document.querySelector('.url').textContent`)).pathname }); await ph.until(`document.querySelector('#name')`, 'entrar a la segunda')
await ph.ev(`document.querySelector('#name').value='<b>Ana</b>';document.querySelector('form').requestSubmit()`); await ph.until(`document.querySelector('.hand')`, 'mano de la segunda, sin volver a confirmar el nombre')
await tv.until(`document.querySelector('#start:not([disabled])')`, 'empezar la segunda'); await tv.click('Empezar')
await tv.until(`document.querySelector('#options')`, 'segunda partida'); await noClip()
if (!await tv.ev(`return seisCostas.back()&&document.activeElement.id==='pause'`)) problems.push('Atrás no abre las opciones de una partida en curso')
await sleep(100); await tv.shot('tv-opciones'); for (const key of ['ArrowDown', 'ArrowDown', 'ArrowRight', 'ArrowUp', 'ArrowLeft']) { await press(tv, key); if (!await tv.ev(`return document.querySelector('.options').contains(document.activeElement)`)) problems.push('El foco sale de las opciones con ' + key) }
if (!await tv.ev(`return seisCostas.back()&&!document.querySelector('.options')&&document.activeElement.id==='options'`)) problems.push('Atrás no cierra las opciones')

await ph.cdp('Page.navigate', { url: 'about:blank' })
await tv.until(`document.querySelector('.status').textContent.startsWith('Esperando un celular')`, 'la espera sin celulares'); await tv.shot('tv-espera')
const past = await ph.cdp('Page.getNavigationHistory'); await ph.cdp('Page.navigateToHistoryEntry', { entryId: past.entries[past.currentIndex - 1].id }); await tv.until(`!document.querySelector('.status').textContent.startsWith('Esperando un celular')`, 'seguir al volver el celular'); await ph.until(`document.querySelector('.hand')`, 'mano al volver')
await pause('Terminar partida')
if (!await tv.ev(`return document.querySelector('#awake').paused`)) problems.push('En pausa la TV no puede descansar')
await tv.cdp('Emulation.setDeviceMetricsOverride', { width: 1280, height: 720, deviceScaleFactor: 1, mobile: false }); await sleep(150); await tv.shot('tv-pausa')
await tv.click('Terminar partida'); await tv.until(`document.activeElement.id==='keep'`, 'confirmar en la partida'); await sleep(150); await tv.shot('tv-terminar')
if (!await tv.ev(`return [...document.querySelectorAll('.options,.options button,.sure')].every(x=>{const r=x.getBoundingClientRect();return r.top>=0&&r.bottom<=innerHeight&&r.right<=innerWidth})`)) problems.push('La confirmación no entra en 1280x720')
await tv.click('Sí, terminar')
await tv.until(`/sin ganador/.test(document.querySelector('.status').textContent)&&!document.querySelector('#options,.options')`, 'final sin ganador en la TV'); await ph.until(`/sin ganador/.test(document.querySelector('.status').textContent)`, 'final sin ganador en el celular')
await tv.shot('tv-terminada'); await ph.shot('celular-terminada')
await tv.click('Menú'); await tv.until(`document.querySelector('#new')`, 'menú'); if (await tv.ev(`return !!document.querySelector('#end0')`)) problems.push('La partida terminada sigue en el menú')
problems.push(...new Set(errors.filter(e => !problems.includes(e))))
console.log(problems.length ? 'FALLA\n' + problems.join('\n') : `OK: ${status}`, '| pantallas:', [...seen].join(', '), '| comprar:', [...reasons].join(', '))
end(problems.length ? 1 : 0)
