// Partida completa contra el servidor real: una TV, un celular y tres bots.
// Uso: node tools/smoke.mjs <url> <códigoTV> [contenedor a matar y reiniciar a mitad de partida]
import { execFileSync } from 'node:child_process'
const [base, code, container] = process.argv.slice(2)
const sleep = ms => new Promise(r => setTimeout(r, ms))
const limit = setTimeout(() => { console.error('FALLA: se agotó el tiempo'); process.exit(1) }, 100_000)
const api = async (path, body, tv) => {
  const r = await fetch(base + path, { method: 'POST', body: JSON.stringify(body), headers: { 'content-type': 'application/json', ...(tv && { authorization: `Bearer ${tv}` }) } })
  if (!r.ok) throw new Error(`${path}: ${r.status} ${await r.text()}`)
  return r.json()
}
const ready = async () => { for (let i = 0; i < 100; i++) { try { if ((await fetch(base + '/health')).ok) return } catch {} await sleep(200) } throw new Error('El servidor no responde') }

await ready()
const { tvToken } = await api('/api/tv/pair', { code })
const game = await api('/api/games', {}, tvToken)
const me = await api('/api/join', { joinCode: game.joinCode, name: 'Prueba' })
let n = 0, sent = 0, rejects = 0, maxTurn = 0
const connect = (role, token, onState) => new Promise((ok, bad) => {
  const ws = new WebSocket(base.replace('http', 'ws') + '/ws')
  const cmd = action => { sent++; ws.send(JSON.stringify({ v: 1, type: 'command', gameId: game.gameId, cmdId: `${role}-${process.pid}-${n++}`, action })) }
  ws.onopen = () => ws.send(JSON.stringify({ v: 1, type: 'hello', gameId: game.gameId, role, token }))
  ws.onerror = () => bad(new Error('No se pudo conectar ' + role))
  ws.onmessage = e => {
    const m = JSON.parse(e.data)
    if (m.type === 'reject') { rejects++; console.log('rechazo', role, m.code) }
    if (m.type === 'state') { onState?.(m.view, cmd); ok({ ws, cmd, view: m.view }) }
  }
})
const pick = a => a[Math.floor(Math.random() * a.length)]
let acted = -1
const phone = (v, cmd) => {
  const p = v.public, l = v.legal
  maxTurn = Math.max(maxTurn, p.turn)
  const key = p.rev
  if (p.paused || p.phase === 'LOBBY' || p.phase === 'GAME_OVER' || key === acted) return
  let a
  const offer = p.offers.find(o => o.from !== v.playerId && (o.to === null || o.to === v.playerId) && !o.rejectedBy.includes(v.playerId))
  if (v.mustDiscard) {
    const all = Object.entries(v.hand).flatMap(([r, c]) => Array(c).fill(r)).slice(0, v.mustDiscard), d = {}
    for (const r of all) d[r] = (d[r] ?? 0) + 1
    a = { type: 'DISCARD', resources: d }
  } else if (offer) a = { type: 'OFFER_REJECT', offerId: offer.id }
  else if (p.activePlayerId !== v.playerId) return
  else if (p.phase === 'SETUP_SHELTER') a = { type: 'PLACE_SHELTER', vertexId: pick(l.shelters) }
  else if (p.phase === 'SETUP_WALKWAY') a = { type: 'PLACE_WALKWAY', edgeId: pick(l.walkways) }
  else if (l.roll) a = { type: 'ROLL' }
  else if (l.hexes.length) a = { type: 'MOVE_MIST', hexId: pick(l.hexes) }
  else if (l.stealTargets.length) a = { type: 'STEAL', targetId: pick(l.stealTargets) }
  else if (l.startBuild) a = { type: 'START_BUILD' }
  else if (l.shelters.length) a = { type: 'BUILD_SHELTER', vertexId: pick(l.shelters) }
  else if (l.lighthouses.length) a = { type: 'BUILD_LIGHTHOUSE', vertexId: pick(l.lighthouses) }
  else if (l.endTurn) a = { type: 'END_TURN' }
  if (a) { acted = key; cmd(a) }
}
let over, winner; const done = new Promise(r => over = r)
const watch = v => { if (v.phase === 'GAME_OVER') { winner = v.players[v.winnerId]; over() } }

let tv = await connect('TV', tvToken, watch), ph = await connect('PLAYER', me.playerToken, phone)
for (const seat of [1, 2, 3]) tv.cmd({ type: 'ADD_BOT', seat })
tv.cmd({ type: 'START_GAME' })
if (container) {
  while (maxTurn < 15) await sleep(20)
  execFileSync('docker', ['kill', '-s', 'KILL', container]); const before = maxTurn
  execFileSync('docker', ['start', container]); await ready(); acted = -1
  tv = await connect('TV', tvToken, watch)
  if (!tv.view.paused || tv.view.turn < before) throw new Error(`Mal reanudada: turno ${tv.view.turn}, antes ${before}`)
  console.log(`matado en el turno ${before}, reanudado en pausa en el turno ${tv.view.turn}`)
  ph = await connect('PLAYER', me.playerToken, phone)
  tv.cmd({ type: 'RESUME' })
}
await done; clearTimeout(limit)
console.log(`OK: ganó ${winner.name} con ${winner.publicPoints} PV en el turno ${maxTurn}; ${sent} comandos, ${rejects} rechazos`)
process.exit(rejects ? 1 : 0)
