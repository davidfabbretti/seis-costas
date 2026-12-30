// Mesa completa: cuatro celulares y dos TV simultáneos, con cortes de red y comandos repetidos.
// Verifica que todos vean lo mismo, que nadie vea manos ajenas y que nada se aplique dos veces.
// Uso: node tools/mesa.mjs <url> <códigoTV>. Crea una partida nueva: no usarlo contra el servidor donde se juega.
import assert from 'node:assert/strict'
const [base, code] = process.argv.slice(2)
const CHAOS_TURNS = 40
const sleep = ms => new Promise(r => setTimeout(r, ms))
const pick = a => a[Math.floor(Math.random() * a.length)]
const die = e => { console.error('FALLA:', String(e.message ?? e).slice(0, 400)); process.exit(1) }
process.on('uncaughtException', die); process.on('unhandledRejection', die)
setTimeout(() => die(`se agotó el tiempo en el turno ${turn}, fase ${phase}`), 100_000)

const post = (path, body, tv, headers) => fetch(base + path, { method: 'POST', body: JSON.stringify(body),
  headers: { 'content-type': 'application/json', ...(tv && { authorization: `Bearer ${tv}` }), ...headers } })
const api = async (...a) => { const r = await post(...a); assert(r.ok, `${a[0]}: ${r.status}`); return r.json() }
for (let i = 0; ; i++) { try { if ((await fetch(base + '/health')).ok) break } catch {} if (i > 150) die('El servidor no responde'); await sleep(200) }

const { tvToken } = await api('/api/tv/pair', { code })
const game = await api('/api/games', {}, tvToken)
assert(game.joinUrl.startsWith(base + '/j/'), 'el QR no apunta a la dirección pública')

// Doce personas intentan entrar a la vez en cuatro asientos.
const joins = await Promise.all(Array.from({ length: 12 }, (_, i) => post('/api/join', { joinCode: game.joinCode, name: 'P' + i })))
const seats = await Promise.all(joins.filter(r => r.ok).map(r => r.json()))
assert.equal(seats.length, 4); assert.equal(new Set(seats.map(s => s.playerId)).size, 4)
assert(joins.every(r => r.ok || r.status === 409))

let turn = 0, phase = '', chaos = true, over, compared = 0
const done = new Promise(r => over = r)
const stats = { cortes: 0, reemplazos: 0, repetidos: 0, aplicados: 0, rechazos: {} }
const seen = new Map() // rev → vista pública, igual para todos
const sum = o => Object.values(o).reduce((a, b) => a + b, 0)

function check(v, seat) {
  const p = v.public ?? v
  // El registro puede diferir entre clientes; `type` solo va en la vista de la TV.
  const { type, log, remainingMs, ...common } = p
  const text = JSON.stringify(common)
  if (seen.has(p.rev)) { compared++; assert(text === seen.get(p.rev), `dos clientes ven distinto el rev ${p.rev}`) }
  else { seen.set(p.rev, text); if (seen.size > 2000) seen.delete(seen.keys().next().value) }
  assert(!/"(hand|cards|totalPoints|legal)"/.test(JSON.stringify(p)), 'la vista pública tiene datos privados')
  assert.equal(sum(p.bank) + p.players.reduce((a, x) => a + x.resourceCount, 0), 95, 'se crearon o perdieron recursos')
  for (const e of log) if (e.kind === 'STEAL' && ![e.actor, e.target].includes(seat)) assert.equal(sum(e.resources), 0, 'se filtró un robo')
  if (seat == null) { assert.equal(v.public, undefined); return }
  assert.equal(v.playerId, seat)
  assert.equal(sum(v.hand), p.players[seat].resourceCount)
}

/** Cliente que reconecta y reenvía lo pendiente, como el del celular. */
class Peer {
  pending = new Map(); answers = new Map(); n = 0; rev = -1
  constructor(role, token, seat, play) { Object.assign(this, { role, token, seat, play }); this.open() }
  open() {
    const ws = this.ws = new WebSocket(base.replace('http', 'ws') + '/ws'); let rev = -1
    ws.onopen = () => { ws.send(JSON.stringify({ v: 1, type: 'hello', gameId: game.gameId, role: this.role, token: this.token })); this.pending.forEach(m => ws.send(m)) }
    ws.onerror = () => {}
    ws.onmessage = e => {
      const m = JSON.parse(e.data)
      if (m.type === 'state') {
        if (ws !== this.ws) return
        assert(m.rev >= rev, 'el rev retrocedió'); rev = this.rev = m.rev
        check(m.view, this.seat); this.view = m.view; this.play?.(this)
      } else {
        assert(m.cmdId, `mensaje no entendido: ${m.code}`)
        const text = JSON.stringify(m), before = this.answers.get(m.cmdId)
        if (before) { stats.repetidos++; assert.equal(text, before, 'un comando repetido tuvo otra respuesta') }
        else { this.answers.set(m.cmdId, text); if (m.type === 'ack') stats.aplicados++; else stats.rechazos[m.code] = (stats.rechazos[m.code] ?? 0) + 1 }
        this.pending.delete(m.cmdId)
      }
    }
    ws.onclose = e => {
      if (ws !== this.ws) return
      assert(![4400, 4401, 4404].includes(e.code), `cierre inesperado ${e.code}`)
      setTimeout(() => this.open(), 20 + Math.random() * 100)
    }
  }
  cmd(action) {
    const cmdId = `${this.role}${this.seat ?? pickId(this)}-${this.n++}`, m = JSON.stringify({ v: 1, type: 'command', gameId: game.gameId, cmdId, action })
    this.pending.set(cmdId, m)
    if (this.ws.readyState !== 1) return
    this.ws.send(m); if (Math.random() < .3) this.ws.send(m) // doble toque
  }
  cut() {
    if (this.ws.readyState !== 1) return
    if (Math.random() < .5) { stats.cortes++; this.ws.close() }
    else { stats.reemplazos++; this.open() } // vuelve sin que el servidor sepa que se cayó
  }
}
const ids = new Map(); const pickId = p => ids.get(p) ?? ids.set(p, 'tv' + ids.size).get(p)

function play(me) {
  const v = me.view, p = v.public, l = v.legal, my = v.playerId === p.activePlayerId
  if (p.turn !== turn || p.phase !== phase) { turn = Math.max(turn, p.turn); phase = p.phase }
  if (p.paused || me.pending.size || me.acted === p.rev || p.phase === 'LOBBY' || p.phase === 'GAME_OVER') return
  const offer = p.offers.find(o => o.from !== v.playerId && (o.to === null || o.to === v.playerId) && !o.rejectedBy.includes(v.playerId))
  const mine = p.offers.find(o => o.from === v.playerId), has = Object.keys(v.hand).filter(r => v.hand[r])
  let a
  if (v.mustDiscard) {
    const d = {}; for (const r of Object.entries(v.hand).flatMap(([r, c]) => Array(c).fill(r)).slice(0, v.mustDiscard)) d[r] = (d[r] ?? 0) + 1
    a = { type: 'DISCARD', resources: d }
  } else if (offer) a = { type: Object.entries(offer.want).every(([r, c]) => (v.hand[r] ?? 0) >= c) ? 'OFFER_ACCEPT' : 'OFFER_REJECT', offerId: offer.id } // varios aceptan a la vez
  else if (!my) return
  else if (p.phase === 'SETUP_SHELTER') a = { type: 'PLACE_SHELTER', vertexId: pick(l.shelters) }
  else if (p.phase === 'SETUP_WALKWAY') a = { type: 'PLACE_WALKWAY', edgeId: pick(l.walkways) }
  else if (l.roll) a = { type: 'ROLL' }
  else if (l.hexes.length) a = { type: 'MOVE_MIST', hexId: pick(l.hexes) }
  else if (l.stealTargets.length) a = { type: 'STEAL', targetId: pick(l.stealTargets) }
  else if (mine) { if (mine.rejectedBy.length < 3) return; a = { type: 'OFFER_CANCEL', offerId: mine.id } }
  else if (l.offer && has.length && me.offered !== p.turn) {
    me.offered = p.turn; const give = pick(has)
    a = { type: 'OFFER_CREATE', to: null, give: { [give]: 1 }, want: { [pick(['REED', 'CORAL', 'SALT', 'KELP', 'SLATE'].filter(r => r !== give))]: 1 } }
  } else if (l.startBuild) a = { type: 'START_BUILD' }
  else if (l.lighthouses.length) a = { type: 'BUILD_LIGHTHOUSE', vertexId: pick(l.lighthouses) }
  else if (l.shelters.length) a = { type: 'BUILD_SHELTER', vertexId: pick(l.shelters) }
  else if (l.walkways.length && Math.random() < .5) a = { type: 'BUILD_WALKWAY', edgeId: pick(l.walkways) }
  else if (l.buyCard) a = { type: 'BUY_CARD' }
  else if (l.endTurn) a = { type: 'END_TURN' }
  if (a) { me.acted = p.rev; me.cmd(a) }
}

const watch = me => { if (me.view.phase === 'GAME_OVER') over(me.view.players[me.view.winnerId]) }
const tvs = [new Peer('TV', tvToken, null, watch), new Peer('TV', tvToken, null, watch)]
const phones = seats.map(s => new Peer('PLAYER', s.playerToken, s.playerId, play))
while (![...tvs, ...phones].every(p => p.view)) await sleep(20)
tvs[0].cmd({ type: 'START_GAME' })

while (turn < CHAOS_TURNS && phase !== 'GAME_OVER') { await sleep(60); pick([...phones, ...phones, ...tvs]).cut() }
// Sin más cortes, todos tienen que quedar en el mismo estado; después la terminan un celular y tres bots (X14).
await sleep(500)
phones.forEach(p => p.play = null)
await sleep(500)
assert.equal(new Set([...tvs, ...phones].map(p => p.rev)).size, 1, 'quedaron clientes atrasados')
assert.equal([...tvs, ...phones].reduce((a, p) => a + p.pending.size, 0), 0, 'quedaron comandos sin respuesta')
phones[0].play = play
if (phase !== 'GAME_OVER') for (const s of seats.slice(1)) tvs[0].cmd({ type: 'SEAT_TO_BOT', seat: s.playerId })
const winner = await done
const { rechazos, ...rest } = stats
console.log(`OK: ganó ${winner.name}; ${turn} turnos, los primeros ${CHAOS_TURNS} con cortes; vistas comparadas: ${compared};`, JSON.stringify(rest), 'rechazos:', JSON.stringify(rechazos))
process.exit(0)
