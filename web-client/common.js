export const RES = {
  REED: { name: 'Junco', c: '#7FA650', d: '#5B7F36' }, CORAL: { name: 'Coral', c: '#E0705A', d: '#B34E3D' },
  SALT: { name: 'Sal', c: '#E9E4D4', d: '#B9B29B' }, KELP: { name: 'Alga', c: '#2FA38A', d: '#1D7565' },
  SLATE: { name: 'Piedra', c: '#8C94B8', d: '#626A90' },
}
export const KINDS = Object.keys(RES)
export const COLORS = ['#FFB62E', '#F0419B', '#35D6E6', '#FFF6E0']
export const CARDS = {
  LOOKOUT: ['Vigía', 'Mové la Bruma y robá un recurso.'],
  LOW_TIDE: ['Marea baja', 'Colocá dos pasarelas gratis.'],
  SALVAGE: ['Naufragio', 'Tomá dos recursos del banco.'],
  SEA_TOLL: ['Tributo del mar', 'Todos te entregan un recurso a elección.'],
  LEGEND: ['Leyenda', 'Vale 1 punto. Se revela sola al ganar.'],
}
/** Reglas B1 a B4. */
export const COSTS = [
  { piece: 'WALKWAY', name: 'Pasarela', gives: 'Suma a la travesía', cost: { REED: 1, CORAL: 1 } },
  { piece: 'SHELTER', name: 'Refugio', gives: '1 PV', cost: { REED: 1, CORAL: 1, SALT: 1, KELP: 1 } },
  { piece: 'LIGHTHOUSE', name: 'Faro', gives: '2 PV, reemplaza un refugio', cost: { KELP: 2, SLATE: 3 } },
  { piece: 'CARD', name: 'Carta', gives: 'Efecto sorpresa', cost: { SALT: 1, KELP: 1, SLATE: 1 } },
]
const ERRORS = {
  INSUFFICIENT_RESOURCES: 'No te alcanzan los recursos.', NOT_YOUR_TURN: 'No es tu turno.', WRONG_PHASE: 'Eso no se puede hacer en este momento.',
  TOO_CLOSE: 'Hay otra construcción demasiado cerca.', NOT_CONNECTED: 'Tiene que conectar con tus pasarelas.', OCCUPIED: 'Ese lugar ya está ocupado.',
  NO_PIECES: 'No te quedan piezas de ese tipo.', BANK_EMPTY: 'El banco no tiene ese recurso.', OFFER_UNAVAILABLE: 'La oferta ya no está disponible.',
  OFFER_ALREADY_OPEN: 'Ya tenés una oferta abierta.', EMPTY_SIDE: 'La oferta tiene que incluir recursos de ambos lados.', SAME_RESOURCE: 'No puede ser el mismo recurso de ambos lados.',
  PAUSED: 'La partida está en pausa.', STORAGE_ERROR: 'El servidor no pudo guardar. Probá de nuevo.', SEAT_TAKEN_BY_BOT: 'Un bot tiene tu asiento.',
  SEAT_IS_BOT: 'Ese lugar es de un bot.', SEAT_OFFLINE: 'Ese celular no está conectado. Al volver, recupera su lugar.',
  SEATS_EMPTY: 'Faltan ocupar asientos.', PHONE_REQUIRED: 'Tiene que haber al menos un celular jugando.', BAD_CODE: 'El código no es correcto.', TOO_MANY_ATTEMPTS: 'Demasiados intentos. Esperá un minuto.',
  NO_SEAT: 'La partida ya empezó o está completa.', BAD_NAME: 'Escribí un nombre de hasta 16 letras.', NAME_SEATED: 'Ese nombre ya está en esta partida. Usá otro.',
  PROFILES_UNAVAILABLE: 'Ahora no se pueden usar perfiles. Podés jugar como invitado.', CANNOT_OPEN: 'No se pudo abrir la partida.',
  CANNOT_END: 'No se pudo terminar la partida.', NOT_FOUND: 'Esa partida ya no está disponible.',
  BAD_TEXT: 'Escribí un mensaje de hasta 120 letras.', CHAT_TOO_FAST: 'Vas muy rápido. Esperá unos segundos para volver a escribir.',
}
export const errorText = c => ERRORS[c] ?? `No se pudo completar (${c}).`

const fill = (e, props, kids) => {
  for (const [k, v] of Object.entries(props ?? {})) {
    if (v == null || v === false) continue
    if (k.startsWith('on')) e.addEventListener(k.slice(2), v)
    else if (k === 'vars') for (const [n, x] of Object.entries(v)) e.style.setProperty(n, x)
    else if (k === 'value') e.value = v
    else e.setAttribute(k, v === true ? '' : v)
  }
  e.append(...kids.flat(9).filter(x => x != null && x !== false))
  return e
}
export const h = (tag, props, ...kids) => fill(document.createElement(tag), props, kids)
export const s = (tag, props, ...kids) => fill(document.createElementNS('http://www.w3.org/2000/svg', tag), props, kids)

/** Reemplaza el contenido aceptando listas y valores vacíos, igual que h(). */
export const mount = (e, ...kids) => { e.replaceChildren(); return fill(e, null, kids) }
export const credit = () => h('p', { class: 'credit' }, 'Desarrollado por ', h('a', { href: 'https://www.hdsoluciones.com.ar', target: '_blank', rel: 'noopener' }, 'HD Soluciones'))
/** X14: hay alguien jugando desde un celular, sin contar el asiento [except]. */
export const hasPhone = (players, except) => players.some(p => p.id !== except && p.connected && !p.isBot)
export const plural = (n, one, many) => `${n} ${n === 1 ? one : many}`

let timer
export function toast(text) {
  const t = document.getElementById('toast')
  t.textContent = text; t.classList.add('on')
  clearTimeout(timer); timer = setTimeout(() => t.classList.remove('on'), 3500)
}
export async function api(path, body, token) {
  let r
  try {
    r = await fetch(path, { method: body ? 'POST' : 'GET', body: body && JSON.stringify(body), headers: { 'content-type': 'application/json', ...(token && { authorization: 'Bearer ' + token }) } })
  } catch { throw { code: 'OFFLINE', message: 'No hay conexión con el servidor.' } }
  const data = await r.json().catch(() => ({}))
  if (!r.ok) throw { ...data, status: r.status, message: errorText(data.code) }
  return data
}
export const storage = {
  get(k) { try { return JSON.parse(localStorage.getItem(k)) } catch { return null } },
  set(k, v) { try { localStorage.setItem(k, JSON.stringify(v)) } catch { /* navegación privada */ } },
  del(k) { try { localStorage.removeItem(k) } catch { /* ídem */ } },
}

/** Conexión con reintentos. Un comando sin respuesta se reenvía con el mismo cmdId, que el servidor no repite. */
export function connect({ gameId, role, token, onState, onStatus, onFatal, onGone }) {
  // crypto.randomUUID no existe en http://, así que se arma a mano.
  const prefix = [...crypto.getRandomValues(new Uint8Array(8))].map(b => b.toString(16).padStart(2, '0')).join('')
  const pending = new Map()
  let ws, n = 0, wait = 400, rev = -1, retry, dead = false, away = false
  const send = m => ws?.readyState === 1 && ws.send(JSON.stringify(m))
  const open = () => {
    clearTimeout(retry)
    if (dead || away) return
    const mine = ws = new WebSocket(`${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/ws`)
    mine.onopen = () => { rev = -1; send({ v: 1, type: 'hello', gameId, role, token }); pending.forEach(send) }
    mine.onmessage = e => {
      const m = JSON.parse(e.data)
      if (m.type === 'state' && m.rev >= rev) { rev = m.rev; wait = 400; onStatus(true); onState(m.view) }
      else if (m.type === 'ack') pending.delete(m.cmdId)
      else if (m.type === 'reject') { pending.delete(m.cmdId); toast(errorText(m.code)) }
    }
    mine.onclose = e => {
      if (mine !== ws || dead) return
      onStatus(false)
      if (e.code === 4401 || e.code === 4409) { dead = true; onFatal(e.code); return }
      if (e.code === 4404 && onGone) { dead = true; onGone(); return }
      retry = setTimeout(open, wait); wait = Math.min(wait * 1.7, 4000)
    }
  }
  const wake = () => { if (!document.hidden && !dead && ws.readyState > 1) { wait = 400; open() } }
  // Al ir a otra página, el navegador puede guardar esta «dormida» con la conexión abierta: figuraría conectada sin estarlo.
  const leave = () => { away = true; ws.close() }, back = () => { if (away) { away = false; wait = 400; open() } }
  document.addEventListener('visibilitychange', wake); addEventListener('online', wake); addEventListener('pagehide', leave); addEventListener('pageshow', back)
  open()
  return {
    act(action) { const m = { v: 1, type: 'command', gameId, cmdId: `${prefix}-${n++}`, action }; pending.set(m.cmdId, m); send(m) },
    close() { dead = true; ws.close(); document.removeEventListener('visibilitychange', wake); removeEventListener('online', wake); removeEventListener('pagehide', leave); removeEventListener('pageshow', back) },
  }
}

const list = r => Object.entries(r).map(([k, c]) => `${c} ${RES[k].name.toLowerCase()}`).join(', ')
export { list as resText }
export function logText(e, players) {
  const a = players[e.actor].name, t = e.target != null ? players[e.target].name : ''
  const what = Object.keys(e.resources).length ? list(e.resources) : null
  switch (e.kind) {
    case 'ROLL': return `${a} sacó ${e.amount}`
    case 'GAIN': return `${a} recibió ${what}`
    case 'SHELTER': return `${a} fundó un refugio`
    case 'WALKWAY': return `${a} tendió una pasarela`
    case 'LIGHTHOUSE': return `${a} levantó un faro`
    case 'DISCARD': return `${a} descartó ${what ?? e.amount + ' recursos'}`
    case 'MIST': return `${a} movió la Bruma`
    case 'STEAL': return `${a} le robó ${what ?? 'un recurso'} a ${t}`
    case 'BANK_TRADE': return `${a} cambió ${what} con el banco`
    case 'TRADE': return `${a} y ${t} intercambiaron`
    case 'BUY_CARD': return `${a} compró una carta`
    case 'TOLL': return `${a} cobró ${what} a ${t}`
    case 'GREAT_CROSSING': return `${a} tiene la Gran travesía`
    case 'COAST_GUARD': return `${a} lidera la Guardia costera`
    case 'WIN': return `${a} ganó la partida`
    default: return e.kind.startsWith('PLAY_') ? `${a} jugó ${CARDS[e.kind.slice(5)]?.[0]}` : `${a}: ${e.kind}`
  }
}
