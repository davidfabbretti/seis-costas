import { credit, hasPhone, COLORS, COSTS, h, s, mount, plural, api, storage, connect, logText, resText, toast } from './common.js'
import { createBoard, badge, pieceIcon, costIcons, awards } from './board.js'
import { play, replay, dropClip, cheering } from './fx.js'
import { welcome, leave } from './intro.js'
import { awake } from './awake.js'

const app = document.getElementById('app'), KEY = 'seis-costas-tv'
let token = storage.get(KEY), game, link, view, last, online = false, ending = false
let cheer // festejo en curso: el panel del final espera a que termine
let visit = 0, poll, undo // menú: visita actual, próxima consulta y cómo cancelar la pregunta abierta
const POLL = 3000
const quit = () => { clearTimeout(poll); undo = null; return ++visit }
const board = createBoard('Tablero de la partida')
const btn = (label, f, cls = '', id) => h('button', { class: cls, onclick: f, id }, label)
const ICONS = {
  play: 'M7 4.5v15l12-7.5z', plus: 'M12 5v14M5 12h14', close: 'M6 6l12 12M18 6L6 18',
  list: 'M4 6h16M4 12h16M4 18h16', podium: 'M9 20V6h6v14M9 11H3v9h18v-6h-6', robot: 'M12 3v4M5 7h14v12H5zM9.500 11.500v1.500M14.500 11.500v1.500M9.500 16h5M2 11v4M22 11v4', help: 'M12 6.5C10 5 7 4.500 3 5v13.500c4-.5 7 0 9 1.500 2-1.500 5-2 9-1.500V5c-4-.5-7 0-9 1.500zM12 6.500V20',
}
const icon = k => s('svg', { class: 'ico', viewBox: '0 0 24 24', 'aria-hidden': 'true' }, s('path', { d: ICONS[k] }))
const focus = () => app.querySelector('button.main, input, button')?.focus()

document.body.addEventListener('intro-end', focus)

function pair(error) {
  quit(); awake(false); welcome()
  const code = h('input', { id: 'code', autocomplete: 'off', required: true })
  mount(app, h('form', {
    class: 'join', onsubmit: async e => {
      e.preventDefault()
      try { token = (await api('/api/tv/pair', { code: code.value })).tvToken; storage.set(KEY, token); home() } catch (x) { pair(x.message) }
    },
  }, h('header', {}, h('h1', {}, 'Seis Costas')), h('div', { class: 'ask' }, h('label', { for: 'code' }, 'Código de emparejamiento del servidor'), code, h('button', { class: 'main' }, 'Emparejar'), h('p', { class: 'error', role: 'alert' }, error ?? '')), credit()))
  code.focus()
}
/** Menú. Se actualiza solo: las salas que abren otras pantallas aparecen para unirse. */
async function home() {
  link?.close(); dropClip(); link = view = last = null; cheer = clearTimeout(cheer); ending = false; awake(false); welcome()
  const mine = quit()
  let games, failed = false, all = false // all: se ve la lista completa de salas
  const go = body => async () => { try { game = await api('/api/games', body, token); start() } catch (x) { toast(x.message); if (x.status === 404) home() } }
  const who = g => g.names.filter(Boolean).join(', ') || (g.live ? 'nueva' : 'vacía')
  const page = (...kids) => mount(app, h('div', { class: 'join' }, h('header', {}, h('h1', {}, 'Seis Costas'), h('p', {}, 'Cuatro familias de fareros, un archipiélago y la bruma')), h('div', { class: 'choices' }, kids), credit()))
  const ask = g => {
    const back = undo = all ? rooms : list
    page(h('p', { role: 'alert' }, `¿Terminar la sala ${g.joinCode}${g.names.some(Boolean) ? ', de ' + who(g) : ', que está vacía'}? Queda sin ganador y no se puede reanudar.`), h('div', { class: 'saved' },
      btn('No, volver', back, 'main', 'keep'), btn('Sí, terminar', () => end(g.gameId, home), '', 'end'))); focus()
  }
  const ranking = async () => {
    let rows
    try { rows = await api('/api/ranking', null, token) } catch (x) { return x.status === 401 ? pair() : toast(x.code === 'PROFILES_UNAVAILABLE' ? 'Ahora no se puede leer el ranking.' : x.message) }
    if (mine !== visit) return
    undo = () => { list(); document.getElementById('ranking').focus() }
    const cell = (tag, ...kids) => h(tag, tag === 'th' ? { scope: 'col' } : {}, kids)
    mount(app, h('div', { class: 'join', id: 'rank' }, h('header', {}, h('h1', {}, 'Ranking')),
      rows.length ? h('table', {}, h('thead', {}, h('tr', {}, ['', 'Jugador', 'Ganadas', 'Jugadas', 'Promedio de PV'].map(t => cell('th', t)))),
        h('tbody', {}, rows.map(r => h('tr', {}, cell('td', r.position + '.º'), cell('td', r.name), cell('td', String(r.wins)), cell('td', String(r.games)), cell('td', r.average.toFixed(1).replace('.', ','))))))
        : h('p', {}, 'Todavía no hay partidas para el ranking.'),
      h('footer', {}, h('small', {}, 'Cuentan las partidas con al menos dos personas. Si empatan en ganadas, define el promedio.'), btn('Volver', undo, 'main', 'keep')), credit()))
    focus()
  }
  /** Primero las que tienen alguien conectado, en un orden que no cambia mientras se juega; después, las guardadas más recientes. */
  const open = () => games.filter(g => !g.finished).sort((a, b) => b.live - a.live || (a.live ? a.joinCode.localeCompare(b.joinCode) : 0))
  const row = (g, i) => h('div', { class: 'resume' },
    btn([icon('play'), h('span', {}, g.live ? 'Unirse' : 'Reanudar', h('span', { class: 'sr' }, ': '), h('small', {}, `Sala ${g.joinCode} · ${who(g)}`))], go({ resume: g.gameId }), i ? '' : 'main', g.gameId),
    btn([icon('close'), h('span', { class: 'sr' }, `Terminar: sala ${g.joinCode}, ${who(g)}`)], () => ask(g), '', 'end' + i))
  /** Redibuja sin mover el foco de quien está eligiendo. */
  const keep = draw => { const kept = document.activeElement?.id; draw(); const same = kept && document.getElementById(kept); same ? same.focus() : focus() }
  const rooms = () => keep(() => {
    all = true; undo = () => { list(); document.getElementById('rooms')?.focus() }
    page(h('div', { class: 'menu' }, h('div', { class: 'rooms' }, open().map(row)), btn('Volver', undo, '', 'back')))
  })
  const list = () => keep(() => {
    all = false; undo = null
    const now = open(), more = now.length > 3
    page(h('div', { class: 'menu' }, now.slice(0, more ? 2 : 3).map(row),
      more && h('div', { class: 'resume all' }, btn([icon('list'), `Ver las ${now.length} salas`], rooms, '', 'rooms')),
      btn([icon('plus'), 'Crear sala'], go({}), now.length ? '' : 'main', 'new'), btn([icon('podium'), 'Ranking'], ranking, '', 'ranking'),
      btn([icon('help'), 'Cómo se juega'], () => { history.replaceState(null, '', '#menu'); location.href = '/instrucciones' }, '', 'help')))
  })
  const refresh = async () => {
    try {
      const now = document.hidden && games ? games : (await api('/api/games', null, token)).map(({ gameId, joinCode, names, finished, live }) => ({ gameId, joinCode, names, finished, live }))
      if (mine !== visit) return
      if (JSON.stringify(now) !== JSON.stringify(games)) { games = now; if (all && undo !== rooms) open().length > 3 ? rooms() : list(); else if (!undo) list() }
    } catch (x) {
      if (mine !== visit) return
      if (x.status === 401) return pair()
      if (!games && !failed) { failed = true; mount(app, h('div', { class: 'join' }, h('header', {}, h('h1', {}, 'Seis Costas'), h('p', {}, x.message)), h('div', { class: 'choices' }, btn('Reintentar', home, 'main')))); focus() }
    }
    poll = setTimeout(refresh, POLL)
  }
  refresh()
}
async function end(id, then) { try { await api(`/api/games/${id}/end`, {}, token); then() } catch (x) { toast(x.message) } }
function start() {
  quit(); said = []; heard = null
  link = connect({
    gameId: game.gameId, role: 'TV', token, onState: v => {
      const prev = last; view = last = v; online = true
      if (v.phase !== 'GAME_OVER') { if (cheer) dropClip(); cheer = clearTimeout(cheer) }
      else if (prev && prev.phase !== 'GAME_OVER' && v.winnerId != null) cheer = setTimeout(party, 200)
      hear(v.chat ?? []); render(); play(prev, v)
    }, onStatus: ok => { online = ok; if (!ok) last = null; if (view) render() },
    onFatal: () => { storage.del(KEY); token = null; pair('Hay que emparejar de nuevo.') },
    onGone: () => { toast('Esa partida ya no está abierta.'); home() },
  })
}
/** Mensajes del chat recién llegados: quedan un rato a la vista. Los anteriores a la primera vista no se muestran. */
const SAY_MS = 10000
let said = [], heard = null
function hear(chat) {
  const n = chat.at(-1)?.n ?? 0
  if (heard === null) heard = n
  if (n < heard) heard = 0 // el servidor se reinició
  const fresh = chat.filter(x => x.n > heard).map(x => ({ ...x, until: performance.now() + SAY_MS }))
  heard = n
  if (!fresh.length) return
  said = [...fresh.reverse(), ...said].slice(0, 2)
  setTimeout(() => { said = said.filter(x => x.until > performance.now()); if (view) render() }, SAY_MS + 50)
}
const says = () => said.length > 0 && h('ul', { class: 'says', 'aria-label': 'Chat' }, said.map(x => h('li', {}, badge(x.from), h('p', {}, h('b', {}, view.players[x.from].name), ' ', x.text))))
/** El panel del final espera a que termine el festejo. */
function party() {
  if (cheering()) { cheer = setTimeout(party, 200); return }
  cheer = null; if (view?.phase === 'GAME_OVER') render()
}
const act = a => () => link.act(a)
const qr = () => s('svg', { viewBox: `-3 -3 ${game.qr.length + 6} ${game.qr.length + 6}`, class: 'qr', role: 'img', 'aria-label': 'Código QR para entrar', 'shape-rendering': 'crispEdges' },
  s('rect', { x: -3, y: -3, width: '100%', height: '100%', fill: '#fff' }), s('path', { fill: '#000', d: game.qr.flatMap((r, y) => [...r].map((c, x) => c === '1' ? `M${x},${y}h1v1h-1z` : '')).join('') }))

/** Final de la partida: queda el ganador y qué hacer después. */
function finale() {
  const w = view.players[view.winnerId], ready = hasPhone(view.players)
  return h('section', { class: 'final', vars: w && { '--c': COLORS[w.id] } }, h('div', { class: 'won' }, w && badge(w.id), h('div', {}, h('h2', {}, w ? `¡Ganó ${w.name}!` : 'Partida terminada'), h('p', {}, w ? `${w.publicPoints} puntos de victoria` : 'Quedó sin ganador'))),
    h('div', { class: 'btns' }, h('button', { class: ready ? 'main' : '', id: 'again', disabled: !ready || !online, onclick: act({ type: 'REMATCH' }) }, ready ? 'Otra partida' : 'Falta conectar un celular'), btn('Menú', home, ready ? '' : 'main', 'home')))
}

const PHASE = { SETUP_SHELTER: 'funda un refugio', SETUP_WALKWAY: 'tiende una pasarela', PRE_ROLL: 'va a tirar los dados', DISCARD: 'espera los descartes', MOVE_MIST: 'mueve la Bruma', STEAL: 'elige a quién robarle', TRADE: 'está intercambiando', BUILD: 'está construyendo' }
function render() {
  leave(); awake(!view.paused && (view.phase === 'LOBBY' || hasPhone(view.players)) && view.phase !== 'GAME_OVER')
  if (!view.paused) ending = false
  const kept = document.activeElement?.id
  if (view.phase === 'LOBBY') {
    const full = view.players.every(p => p.name), ready = full && hasPhone(view.players)
    const last = p => view.players.every(q => q === p || q.isBot) // X14: ese lugar es para una persona
    mount(app, h('div', { class: 'lobby' }, h('div', {}, qr(), h('p', {}, 'Escaneá para entrar'), h('p', { class: 'url' }, game.joinUrl)),
      h('div', {}, h('h1', {}, `Sala ${game.joinCode}`), view.players.map(p => h('div', { class: 'row' }, badge(p.id), h('span', {}, p.name || 'Lugar libre'), p.name ? h('small', {}, p.isBot ? 'bot' : p.connected ? 'conectado' : 'desconectado') : last(p) ? h('small', {}, 'para un celular') : btn('Poner un bot', act({ type: 'ADD_BOT', seat: p.id }), '', 'bot' + p.id))),
        h('button', { class: 'main', id: 'start', disabled: !ready, onclick: act({ type: 'START_GAME' }) }, full && !ready ? 'Falta conectar un celular' : 'Empezar'), btn('Volver', home, 'quiet', 'back')), says()))
  } else {
    board.update(view.board)
    const active = view.players[view.activePlayerId], over = view.phase === 'GAME_OVER'
    mount(app, h('div', { class: 'table' }, h('div', { class: 'map' }, board.svg, awards(view.players), over && !cheer && finale()),
      h('aside', {},
        h('p', { class: 'status', role: 'status' }, !online ? 'Reconectando…' : over ? view.winnerId == null ? 'Partida terminada, sin ganador' : `¡Ganó ${view.players[view.winnerId].name}!` : view.paused ? 'Partida en pausa' : !hasPhone(view.players) ? 'Esperando un celular' : `${active.name} ${PHASE[view.phase]}`, view.dice.length > 0 && h('span', { class: 'dice' }, view.dice.map(d => h('i', {}, String(d))))),
        view.players.map(p => h('div', { class: `player${p.id === view.activePlayerId ? ' active' : ''}`, 'data-p': p.id }, badge(p.id), h('div', {}, h('p', { class: 'who' }, h('b', {}, p.name), h('small', {}, [p.isBot && 'Bot', !p.isBot && !p.connected && 'Desconectado', p.hasGreatCrossing && 'Gran travesía', p.hasCoastGuard && 'Guardia costera'].filter(Boolean).join(' · '))), h('small', {}, [plural(p.resourceCount, 'recurso', 'recursos'), plural(p.cardCount, 'carta', 'cartas'), plural(p.lookoutsPlayed, 'vigía', 'vigías'), `travesía ${p.crossingLength}`].join(' · '))),
          robot(p, over), h('strong', {}, String(p.publicPoints), h('small', {}, 'PV')))),
        view.offers.map(o => h('p', { class: 'offer' }, `${view.players[o.from].name} ofrece ${resText(o.give)} por ${resText(o.want)}${o.to != null ? ' a ' + view.players[o.to].name : ''}`)),
        says() || h('section', { class: 'plays' }, h('h3', {}, 'Últimas jugadas'), h('ul', { class: 'log' }, view.log.slice(-12).reverse().map(e => h('li', {}, badge(e.actor), h('span', {}, logText(e, view.players)))))),
        h('section', { class: 'costs', 'aria-label': 'Costos' }, COSTS.map(c => h('div', { class: 'cost' }, pieceIcon(c.piece, view.activePlayerId), h('div', {}, h('b', {}, c.name), costIcons(c.cost))))),
        ending && !over && view.paused ? h('div', { class: 'btns' }, h('p', { class: 'sure', role: 'alert' }, '¿Terminar la partida? Queda sin ganador y no se puede reanudar.'),
          btn('No, volver', () => { ending = false; render() }, 'main', 'keep'), btn('Sí, terminar', () => end(game.gameId, () => { ending = false }), '', 'end')) :
        h('div', { class: 'btns' }, !over && btn(view.paused ? 'Reanudar' : 'Pausar', act({ type: view.paused ? 'RESUME' : 'PAUSE' }), view.paused ? 'main' : '', 'pause'), !over && view.paused && btn('Terminar partida', () => { ending = true; render() }, '', 'finish'), !over && view.paused && btn('Menú', home, '', 'home')))))
  }
  (kept && document.getElementById(kept) || app.querySelector('button.main:not([disabled]), button:not([disabled])'))?.focus({ preventScroll: true })
  replay()
}
/** Quién juega ese lugar. Encendido: un bot. Solo se puede tocar si hay una persona a quien reemplazar o devolverle el asiento. */
function robot(p, over) {
  const back = p.isBot && p.connected // cedido, con el celular esperando
  if (p.isBot && !back || over) return p.isBot && h('span', { class: 'robot on', title: 'Juega un bot' }, icon('robot'))
  const label = back ? `Devolverle el lugar a ${p.name}` : `Que un bot juegue por ${p.name}`
  return h('button', { class: `robot${back ? ' on' : ''}`, id: 'robot' + p.id, title: label, 'aria-label': label, 'aria-pressed': String(back), disabled: !back && !hasPhone(view.players, p.id), onclick: () => link.act({ type: 'SEAT_TO_BOT', seat: p.id, on: !back }) }, icon('robot'))
}
/** Botón Atrás del control: deshace un paso. Falso si no queda nada que deshacer y la app puede cerrarse (docs/android-tv.md). */
function back() {
  if (undo) undo()
  else if (!view) return false
  else if (ending) { ending = false; render() }
  else if (view.phase === 'LOBBY' || view.phase === 'GAME_OVER' || view.paused) home()
  else toast('Para salir, pausá la partida y elegí Menú.')
  return true
}
window.seisCostas = { back }
// Flechas del control remoto: foco al botón más cercano en esa dirección.
addEventListener('keydown', e => {
  if (e.key === 'Escape') return void back()
  const d = { ArrowUp: [0, -1], ArrowDown: [0, 1], ArrowLeft: [-1, 0], ArrowRight: [1, 0] }[e.key], from = document.activeElement
  if (!d || from?.tagName === 'INPUT' && d[0]) return
  const c = el => { const r = el.getBoundingClientRect(); return [r.x + r.width / 2, r.y + r.height / 2, r] }, a = c(from ?? app)
  // Primero lo que está justo enfrente, aunque no esté centrado; entre varios a igual distancia, el primero.
  const facing = (p, q) => d[0] ? p.top < q.bottom && q.top < p.bottom : p.left < q.right && q.left < p.right
  const best = [...app.querySelectorAll('button:not([disabled]), input')].filter(x => x !== from).map(x => { const b = c(x), dx = b[0] - a[0], dy = b[1] - a[1], f = Math.round(dx * d[0] + dy * d[1]); return [f, facing(a[2], b[2]) ? f : 1e5 + f + 2 * Math.abs(dx * d[1] + dy * d[0]), x] }).filter(x => x[0] > 4).sort((x, y) => x[1] - y[1])[0]
  if (best) { best[2].focus(); e.preventDefault() }
})
token ? home() : pair()
