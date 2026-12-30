import { credit, COSTS, h, s, mount, plural, api, storage, connect, logText, resText, toast } from './common.js'
import { createBoard, badge, pieceIcon, costIcons, awards } from './board.js'
import { play, replay } from './fx.js'
import { welcome, leave } from './intro.js'
import { awake } from './awake.js'

const app = document.getElementById('app'), KEY = 'seis-costas-tv'
let token = storage.get(KEY), game, link, view, last, online = false, menu = false, ending = false
const board = createBoard('Tablero de la partida')
const btn = (label, f, cls = '', id) => h('button', { class: cls, onclick: f, id }, label)
const focus = () => app.querySelector('button.main, input, button')?.focus()

document.body.addEventListener('intro-end', focus)

function pair(error) {
  awake(false); welcome()
  const code = h('input', { id: 'code', autocomplete: 'off', required: true })
  mount(app, h('form', {
    class: 'join', onsubmit: async e => {
      e.preventDefault()
      try { token = (await api('/api/tv/pair', { code: code.value })).tvToken; storage.set(KEY, token); home() } catch (x) { pair(x.message) }
    },
  }, h('header', {}, h('h1', {}, 'Seis Costas')), h('div', { class: 'ask' }, h('label', { for: 'code' }, 'Código de emparejamiento del servidor'), code, h('button', { class: 'main' }, 'Emparejar'), h('p', { class: 'error', role: 'alert' }, error ?? '')), credit()))
  code.focus()
}
async function home() {
  link?.close(); link = view = last = null; menu = ending = false; awake(false); welcome()
  let games
  try { games = await api('/api/games', null, token) } catch (x) {
    if (x.status === 401) return pair()
    mount(app, h('div', { class: 'join' }, h('header', {}, h('h1', {}, 'Seis Costas'), h('p', {}, x.message)), h('div', { class: 'choices' }, btn('Reintentar', home, 'main')))); return focus()
  }
  const go = body => async () => { try { game = await api('/api/games', body, token); start() } catch (x) { toast(x.message); if (x.status === 404) home() } }
  const open = games.filter(g => !g.finished).slice(0, 3), who = g => g.names.filter(Boolean).join(', ') || 'sala vacía'
  const page = (...kids) => { mount(app, h('div', { class: 'join' }, h('header', {}, h('h1', {}, 'Seis Costas'), h('p', {}, 'Cuatro familias de fareros, un archipiélago y la bruma')), h('div', { class: 'choices' }, kids), credit())); focus() }
  const ask = g => page(h('p', { role: 'alert' }, `¿Terminar ${g.names.some(Boolean) ? 'la partida de ' + who(g) : 'la sala vacía'}? Queda sin ganador y no se puede reanudar.`), h('div', { class: 'saved' },
    btn('No, volver', list, 'main', 'keep'), btn('Sí, terminar', () => end(g.gameId, home), '', 'end')))
  const list = () => page(open.map((g, i) => h('div', { class: 'saved' }, btn(`Reanudar: ${who(g)}`, go({ resume: g.gameId }), i ? '' : 'main'), btn('Terminar', () => ask(g), '', 'end' + i))),
    h('div', { class: 'saved' }, btn('Partida nueva', go({}), open.length ? '' : 'main', 'new'),
      btn('Cómo se juega', () => { history.replaceState(null, '', '#menu'); location.href = '/instrucciones' }, '', 'help')))
  list()
}
async function end(id, then) { try { await api(`/api/games/${id}/end`, {}, token); then() } catch (x) { toast(x.message) } }
function start() {
  link = connect({
    gameId: game.gameId, role: 'TV', token, onState: v => { const prev = last; view = last = v; online = true; render(); play(prev, v) }, onStatus: ok => { online = ok; if (!ok) last = null; if (view) render() },
    onFatal: () => { storage.del(KEY); token = null; pair('Hay que emparejar de nuevo.') },
  })
}
const act = a => () => link.act(a)
const qr = () => s('svg', { viewBox: `-3 -3 ${game.qr.length + 6} ${game.qr.length + 6}`, class: 'qr', role: 'img', 'aria-label': 'Código QR para entrar', 'shape-rendering': 'crispEdges' },
  s('rect', { x: -3, y: -3, width: '100%', height: '100%', fill: '#fff' }), s('path', { fill: '#000', d: game.qr.flatMap((r, y) => [...r].map((c, x) => c === '1' ? `M${x},${y}h1v1h-1z` : '')).join('') }))

const PHASE = { SETUP_SHELTER: 'funda un refugio', SETUP_WALKWAY: 'tiende una pasarela', PRE_ROLL: 'va a tirar los dados', DISCARD: 'espera los descartes', MOVE_MIST: 'mueve la Bruma', STEAL: 'elige a quién robarle', TRADE: 'está intercambiando', BUILD: 'está construyendo' }
function render() {
  leave(); awake(!view.paused && view.phase !== 'GAME_OVER')
  if (!view.paused) ending = false
  const kept = document.activeElement?.id
  if (view.phase === 'LOBBY') {
    const ready = view.players.every(p => p.name)
    mount(app, h('div', { class: 'lobby' }, h('div', {}, qr(), h('p', {}, 'Escaneá para entrar'), h('p', { class: 'url' }, game.joinUrl)),
      h('div', {}, h('h1', {}, 'Seis Costas'), view.players.map(p => h('div', { class: 'row' }, badge(p.id), h('span', {}, p.name || 'Lugar libre'), p.name ? h('small', {}, p.isBot ? 'bot' : p.connected ? 'conectado' : 'desconectado') : btn('Poner un bot', act({ type: 'ADD_BOT', seat: p.id }), '', 'bot' + p.id))),
        h('button', { class: 'main', id: 'start', disabled: !ready, onclick: act({ type: 'START_GAME' }) }, 'Empezar'), btn('Volver', home, 'quiet', 'back'))))
  } else {
    board.update(view.board)
    const active = view.players[view.activePlayerId], over = view.phase === 'GAME_OVER'
    mount(app, h('div', { class: 'table' }, h('div', { class: 'map' }, board.svg, awards(view.players)),
      h('aside', {},
        h('p', { class: 'status', role: 'status' }, !online ? 'Reconectando…' : over ? view.winnerId == null ? 'Partida terminada, sin ganador' : `¡Ganó ${view.players[view.winnerId].name}!` : view.paused ? 'Partida en pausa' : `${active.name} ${PHASE[view.phase]}`, view.dice.length > 0 && h('span', { class: 'dice' }, view.dice.map(d => h('i', {}, String(d))))),
        view.players.map(p => h('div', { class: `player${p.id === view.activePlayerId ? ' active' : ''}`, 'data-p': p.id }, badge(p.id), h('div', {}, h('p', { class: 'who' }, h('b', {}, p.name), h('small', {}, [p.isBot && 'Bot', !p.isBot && !p.connected && 'Desconectado', p.hasGreatCrossing && 'Gran travesía', p.hasCoastGuard && 'Guardia costera'].filter(Boolean).join(' · '))), h('small', {}, [plural(p.resourceCount, 'recurso', 'recursos'), plural(p.cardCount, 'carta', 'cartas'), plural(p.lookoutsPlayed, 'vigía', 'vigías'), `travesía ${p.crossingLength}`].join(' · '))),
          menu && !p.isBot ? btn('Ceder a un bot', act({ type: 'SEAT_TO_BOT', seat: p.id }), '', 'cede' + p.id) : h('strong', {}, String(p.publicPoints), h('small', {}, 'PV')))),
        view.offers.map(o => h('p', { class: 'offer' }, `${view.players[o.from].name} ofrece ${resText(o.give)} por ${resText(o.want)}${o.to != null ? ' a ' + view.players[o.to].name : ''}`)),
        h('section', { class: 'plays' }, h('h3', {}, 'Últimas jugadas'), h('ul', { class: 'log' }, view.log.slice(-12).reverse().map(e => h('li', {}, badge(e.actor), h('span', {}, logText(e, view.players)))))),
        h('section', { class: 'costs', 'aria-label': 'Costos' }, COSTS.map(c => h('div', { class: 'cost' }, pieceIcon(c.piece, view.activePlayerId), h('div', {}, h('b', {}, c.name), costIcons(c.cost))))),
        ending && !over && view.paused ? h('div', { class: 'btns' }, h('p', { class: 'sure', role: 'alert' }, '¿Terminar la partida? Queda sin ganador y no se puede reanudar.'),
          btn('No, volver', () => { ending = false; render() }, 'main', 'keep'), btn('Sí, terminar', () => end(game.gameId, () => { ending = false }), '', 'end')) :
        h('div', { class: 'btns' }, !over && btn(view.paused ? 'Reanudar' : 'Pausar', act({ type: view.paused ? 'RESUME' : 'PAUSE' }), view.paused ? 'main' : '', 'pause'), !over && btn(menu ? 'Listo' : 'Asientos', () => { menu = !menu; render() }, '', 'seats'), !over && view.paused && btn('Terminar partida', () => { ending = true; menu = false; render() }, '', 'finish'), (over || view.paused) && btn('Menú', home, '', 'home')))))
  }
  (kept && document.getElementById(kept) || app.querySelector('button.main:not([disabled]), button'))?.focus({ preventScroll: true })
  replay()
}
// Flechas del control remoto: foco al botón más cercano en esa dirección.
addEventListener('keydown', e => {
  const d = { ArrowUp: [0, -1], ArrowDown: [0, 1], ArrowLeft: [-1, 0], ArrowRight: [1, 0] }[e.key], from = document.activeElement
  if (!d || from?.tagName === 'INPUT' && d[0]) return
  const c = el => { const r = el.getBoundingClientRect(); return [r.x + r.width / 2, r.y + r.height / 2] }, a = c(from ?? app)
  const best = [...app.querySelectorAll('button:not([disabled]), input')].filter(x => x !== from).map(x => { const b = c(x), dx = b[0] - a[0], dy = b[1] - a[1], f = dx * d[0] + dy * d[1]; return [f, f + 2 * Math.abs(dx * d[1] + dy * d[0]), x] }).filter(x => x[0] > 4).sort((x, y) => x[1] - y[1])[0]
  if (best) { best[2].focus(); e.preventDefault() }
})
token ? home() : pair()
