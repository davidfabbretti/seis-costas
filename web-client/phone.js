import { credit, hasPhone, RES, KINDS, CARDS, COSTS, h, mount, plural, toast, api, storage, connect, logText, resText } from './common.js'
import { createBoard, resIcon, badge, pieceIcon, costIcons, awardIcon, awards } from './board.js'
import { play, replay } from './fx.js'
import { rules } from './rules.js'
import { createChat } from './chat.js'

const app = document.getElementById('app'), KEY = 'seis-costas'
let urlCode = location.pathname.match(/^\/j\/([^/]+)/)?.[1]?.toUpperCase() ?? ''
let me = storage.get(KEY), link, view, last, online = false, selected = null, sheet = null, draft = {}, turnSeen
const board = createBoard('Tablero de la partida')
const chat = createChat(text => link.act({ type: 'CHAT', text }), () => render())

/** Asientos por código de sala, para volver a cualquiera de las últimas. */
const SEATS = 'asientos', seatIn = code => me?.joinCode === code ? me : storage.get(SEATS)?.[code]
function sit(seat) {
  const { [seat.joinCode]: _, ...rest } = storage.get(SEATS) ?? {}
  me = seat; storage.set(KEY, me)
  storage.set(SEATS, Object.fromEntries([...Object.entries(rest), [seat.joinCode, seat]].slice(-10)))
}
function forget() {
  const { [me.joinCode]: _, ...rest } = storage.get(SEATS) ?? {}
  storage.set(SEATS, rest); storage.del(KEY); me = null
}

const GONE = 'Esa sala ya se cerró. Escaneá el QR de otra o escribí su código.'
/** Olvida la sala del enlace, para que aparezca el campo del código, incluso al recargar o volver atrás. */
function leaveRoom() { urlCode = ''; history.replaceState(null, '', '/') }

/** [typed] conserva lo escrito al volver de la confirmación. */
function joinScreen(error, typed = {}) {
  let busy = false
  view = null; chat.reset()
  const code = h('input', { id: 'code', value: typed.code ?? urlCode, maxlength: 6, autocapitalize: 'characters', autocomplete: 'off', required: true })
  const name = h('input', { id: 'name', maxlength: 16, autocomplete: 'nickname', required: true, value: typed.name ?? storage.get('nombre') ?? '' })
  const msg = h('p', { class: 'error', role: 'alert' }, error ?? '')
  // El nombre ya confirmado en este celular («perfil») no se vuelve a preguntar.
  const enter = async (guest, confirmed = false) => {
    if (busy) return
    busy = true; msg.textContent = ''
    const n = name.value.trim(), c = urlCode || code.value.trim().toUpperCase() // con enlace no se lee el campo: Safari lo vacía al volver atrás
    try {
      if (seatIn(c)) { sit(seatIn(c)); return start() }
      const r = await api('/api/join', { joinCode: c, name: n, guest, confirmed: confirmed || storage.get('perfil') === n })
      sit({ ...r, joinCode: c }); storage.set('nombre', n)
      if (!guest) storage.set('perfil', n)
      start()
    } catch (x) {
      if (x.code === 'NAME_NEW' || x.code === 'NAME_KNOWN') confirmName(x, n, () => enter(false, true), msg, () => joinScreen('', { name: n, code: c }))
      else if (x.code === 'BAD_CODE' && urlCode) { leaveRoom(); joinScreen(GONE, { name: n }) }
      else if (x.code === 'NO_SEAT' && urlCode) { leaveRoom(); joinScreen(x.message, { name: n, code: c }) }
      else if (form.isConnected) msg.textContent = x.message
      else joinScreen(x.message, { name: n, code: c })
    } finally { busy = false }
  }
  const form = h('form', { class: 'join', onsubmit: e => { e.preventDefault(); enter(false) } }, h('h1', {}, 'Seis Costas'), h('p', {}, 'Tu celular es tu mano privada y tu mando.'),
    !urlCode && [h('label', { for: 'code' }, 'Código de la sala'), code],
    h('label', { for: 'name' }, 'Tu nombre'), name, msg, h('button', { class: 'main' }, 'Entrar'),
    h('button', { type: 'button', id: 'guest', onclick: () => form.reportValidity() && enter(true) }, 'Jugar como invitado', h('small', {}, 'No suma al ranking')), h('a', { class: 'button', href: '/instrucciones' }, 'Cómo se juega'), credit())
  mount(app, form)
}
/** Evita perfiles repetidos por un error de tipeo y avisa si el nombre es de otra persona. */
function confirmName({ code, name, games }, typed, yes, msg, back) {
  const isNew = code === 'NAME_NEW'
  mount(app, h('div', { class: 'join', id: 'confirm' },
    h('h1', { tabindex: -1 }, isNew ? `¿Creamos el perfil de ${typed}?` : `¿Sos ${name}?`),
    h('p', {}, isNew ? `«${typed}» es un nombre nuevo. Con él se van a guardar tus partidas para el ranking.`
      : games ? `«${name}» ya jugó ${plural(games, 'partida', 'partidas')} acá.` : `«${name}» ya es el perfil de alguien.`),
    msg, h('button', { class: 'main', onclick: yes }, isNew ? 'Sí, crear perfil' : 'Sí, soy yo'), h('button', { onclick: back }, 'Usar otro nombre')))
  app.querySelector('h1').focus()
}
function start() {
  link?.close(); view = last = null; chat.reset()
  mount(app, h('p', { class: 'center' }, 'Conectando…'))
  link = connect({
    ...me, role: 'PLAYER', token: me.playerToken,
    onState: v => { const prev = last; view = last = v; online = true; render(); play(prev, v) },
    onStatus: ok => { online = ok; if (!ok) last = null; if (view) render() },
    onFatal: code => {
      view = null; chat.close()
      if (code === 4409) mount(app, h('div', { class: 'center' }, h('p', {}, 'Abriste la partida en otra pestaña o dispositivo.'), h('button', { class: 'main', onclick: start }, 'Usar este')))
      else { forget(); joinScreen('Tu lugar en esa partida ya no existe.') }
    },
    onGone: () => { storage.del(KEY); me = null; leaveRoom(); joinScreen(GONE) },
  })
}
const act = a => { selected = null; sheet = null; draft = {}; link.act(a); render() }
const open = (name, d = {}) => { sheet = name; draft = d; render() }

function options() {
  const l = view.legal, ph = view.public.phase, setup = ph.startsWith('SETUP')
  const o = (ids, at, label, f) => ids.map(id => ({ at, id, label, action: f(id) }))
  return [
    ...o(l.shelters, 'vertex', 'Fundar refugio', vertexId => ({ type: setup ? 'PLACE_SHELTER' : 'BUILD_SHELTER', vertexId })),
    ...o(l.lighthouses, 'vertex', 'Levantar faro', vertexId => ({ type: 'BUILD_LIGHTHOUSE', vertexId })),
    ...o(l.walkways, 'edge', 'Tender pasarela', edgeId => ({ type: setup ? 'PLACE_WALKWAY' : 'BUILD_WALKWAY', edgeId })),
    ...o(l.hexes, 'hex', 'Mover la Bruma acá', hexId => ({ type: 'MOVE_MIST', hexId })),
  ]
}
function status(opts) {
  const p = view.public, mine = p.activePlayerId === view.playerId, who = p.players[p.activePlayerId].name
  if (!online) return 'Reconectando…'
  if (p.phase === 'LOBBY') return 'Esperando que empiece la partida en la TV'
  if (p.phase === 'GAME_OVER') return (p.winnerId == null ? 'La partida se terminó sin ganador' : p.winnerId === view.playerId ? '¡Ganaste la partida!' : `Ganó ${p.players[p.winnerId].name}`) + '. En la TV pueden empezar otra'
  if (p.paused) return 'Partida en pausa'
  if (!hasPhone(p.players)) return 'No queda nadie jugando: recargá la página para volver'
  if (p.players[view.playerId].isBot) return 'Un bot está jugando por vos'
  if (view.mustDiscard) return `Tenés que descartar ${plural(view.mustDiscard, 'recurso', 'recursos')}`
  if (p.phase === 'DISCARD') return 'Esperando los descartes'
  if (!mine) return `Juega ${who}`
  return { SETUP_SHELTER: 'Elegí dónde fundar un refugio', SETUP_WALKWAY: 'Elegí una pasarela junto al refugio', PRE_ROLL: 'Es tu turno: tirá los dados', MOVE_MIST: 'Elegí a dónde va la Bruma', STEAL: 'Elegí a quién robarle', TRADE: 'Podés intercambiar', BUILD: opts.length ? 'Tocá el mapa para construir' : 'No te alcanza para construir en el mapa' }[p.phase]
}
/** Por qué no se puede comprar una carta ahora; null si se puede. */
function cardBlock() {
  const p = view.public, cost = COSTS.find(c => c.piece === 'CARD').cost
  const lack = Object.fromEntries(Object.entries(cost).map(([k, n]) => [k, n - (view.hand[k] ?? 0)]).filter(x => x[1] > 0))
  if (view.legal.buyCard) return null
  if (!p.deckCount) return 'No quedan cartas'
  if (sum(lack)) return `Te falta ${resText(lack)}`
  return p.phase === 'PRE_ROLL' ? 'Primero tirá los dados' : 'Primero tocá Ir a construir'
}
const chips = r => h('span', { class: 'chips' }, KINDS.filter(k => r[k]).map(k => h('span', { class: 'chip', vars: { '--c': RES[k].c } }, resIcon(k), h('b', {}, String(r[k])), h('span', { class: 'sr' }, RES[k].name))))

function stepper(key, max) {
  const d = draft[key] ??= {}
  const set = (k, n) => { d[k] = n; if (!n) delete d[k]; render() }
  return h('div', { class: 'steps' }, KINDS.map(k => h('div', { class: 'step', vars: { '--c': RES[k].c } }, resIcon(k), h('span', {}, RES[k].name, h('small', {}, `Tenés ${view.hand[k] ?? 0}`)),
    h('button', { type: 'button', 'aria-label': `Quitar ${RES[k].name}`, disabled: !d[k], onclick: () => set(k, d[k] - 1) }, '−'),
    h('b', {}, String(d[k] ?? 0)),
    h('button', { type: 'button', 'aria-label': `Agregar ${RES[k].name}`, disabled: (d[k] ?? 0) >= max(k), onclick: () => set(k, (d[k] ?? 0) + 1) }, '+'))))
}
const sum = o => Object.values(o ?? {}).reduce((a, b) => a + b, 0)
const choose = (key, items) => h('div', { class: 'choose' }, items.map(([v, label, r]) => h('button', { type: 'button', class: draft[key] === v ? 'on' : '', 'aria-pressed': String(draft[key] === v), vars: r && { '--c': RES[r].c }, onclick: () => { draft[key] = v; render() } }, r && resIcon(r), label)))

function sheetContent() {
  const p = view.public, l = view.legal, has = k => view.hand[k] ?? 0
  if (view.mustDiscard) {
    const n = sum(draft.discard)
    return ['Descartar', false, h('p', {}, `Elegí ${view.mustDiscard}. Llevás ${n}.`), stepper('discard', k => n < view.mustDiscard ? has(k) : 0),
      h('button', { class: 'main', disabled: n !== view.mustDiscard, onclick: () => act({ type: 'DISCARD', resources: draft.discard }) }, 'Descartar')]
  }
  if (l.stealTargets.length) return ['Robar un recurso', false,
    l.stealTargets.map(i => h('button', { class: 'row', onclick: () => act({ type: 'STEAL', targetId: i }) }, badge(i), p.players[i].name, h('small', {}, plural(p.players[i].resourceCount, 'recurso', 'recursos')))),
    h('button', { class: 'quiet', onclick: () => act({ type: 'STEAL', targetId: null }) }, 'No robar')]
  if (sheet === 'bank') {
    if (!Object.keys(l.bankRates).length) return null
    if (!l.bankRates[draft.give]) draft.give = Object.keys(l.bankRates)[0]
    if (draft.get === draft.give) draft.get = null
    return ['Cambiar con el banco', true, h('h3', {}, 'Entregás'), choose('give', Object.entries(l.bankRates).map(([k, n]) => [k, `${n} ${RES[k].name}`, k])),
      h('h3', {}, 'Recibís'), choose('get', KINDS.filter(k => k !== draft.give && p.bank[k] > 0).map(k => [k, `1 ${RES[k].name}`, k])),
      h('button', { class: 'main', disabled: !draft.get, onclick: () => act({ type: 'BANK_TRADE', give: draft.give, get: draft.get }) }, 'Cambiar')]
  }
  if (sheet === 'offer') {
    if (!l.offer) return null
    const mine = p.activePlayerId === view.playerId
    draft.to ??= mine ? 'all' : p.activePlayerId
    return ['Proponer intercambio', true, h('h3', {}, 'Entregás'), stepper('give', k => draft.want?.[k] ? 0 : has(k)), h('h3', {}, 'Pedís'), stepper('want', k => draft.give?.[k] ? 0 : 9),
      h('h3', {}, 'A quién'), mine ? choose('to', [['all', 'Toda la mesa'], ...p.players.filter(x => x.id !== view.playerId).map(x => [x.id, x.name])]) : h('p', {}, p.players[p.activePlayerId].name),
      h('div', { class: 'foot' }, h('p', { role: 'status' }, sum(draft.give) || sum(draft.want) ? `Das ${sum(draft.give) ? resText(draft.give) : '…'}, pedís ${sum(draft.want) ? resText(draft.want) : '…'} · ${draft.to === 'all' ? 'a toda la mesa' : 'a ' + p.players[draft.to].name}` : 'Elegí qué das y qué pedís'),
      h('button', { class: 'main', disabled: !sum(draft.give) || !sum(draft.want), onclick: () => act({ type: 'OFFER_CREATE', to: draft.to === 'all' ? null : draft.to, give: draft.give, want: draft.want }) }, 'Proponer'))]
  }
  if (sheet === 'cards') return ['Tus cartas', true, !view.cards.length && h('p', {}, 'Todavía no tenés cartas.'),
    view.cards.map(c => h('div', { class: 'card' }, h('div', {}, h('b', {}, CARDS[c.kind][0]), h('p', {}, CARDS[c.kind][1]),
      c.kind !== 'LEGEND' && c.boughtOnTurn === p.turn && h('small', {}, 'Comprada este turno: se juega desde el próximo.')),
      c.playable && h('button', { onclick: () => c.kind === 'SALVAGE' || c.kind === 'SEA_TOLL' ? open('play', { card: c }) : act({ type: 'PLAY_CARD', cardId: c.id }) }, 'Jugar')))]
  if (sheet === 'play') {
    const c = view.cards.find(x => x.id === draft.card.id && x.playable); if (!c) return null
    if (c.kind === 'SEA_TOLL') return [CARDS[c.kind][0], true, h('p', {}, CARDS[c.kind][1]), choose('res', KINDS.map(k => [k, RES[k].name, k])),
      h('button', { class: 'main', disabled: !draft.res, onclick: () => act({ type: 'PLAY_CARD', cardId: c.id, resource: draft.res }) }, 'Reclamar')]
    const n = sum(draft.take)
    return [CARDS[c.kind][0], true, h('p', {}, CARDS[c.kind][1]), stepper('take', k => n < 2 ? p.bank[k] ?? 0 : 0),
      h('button', { class: 'main', disabled: n !== 2, onclick: () => act({ type: 'PLAY_CARD', cardId: c.id, resources: draft.take }) }, 'Tomar')]
  }
  if (sheet === 'table') return ['La mesa', true, h('div', { class: 'awards' }, awards(p.players)), p.players.map(x => h('div', { class: 'row' }, badge(x.id), h('div', { class: 'seat' }, x.name, x.isBot && ' · bot', !x.isBot && !x.connected && ' · desconectado',
    h('small', {}, [plural(x.resourceCount, 'recurso', 'recursos'), plural(x.cardCount, 'carta', 'cartas'), plural(x.lookoutsPlayed, 'vigía', 'vigías'), `travesía ${x.crossingLength}`].join(' · '))), h('small', {}, x.publicPoints + ' PV'))),
    h('h3', {}, 'Últimos sucesos'), h('ul', { class: 'log' }, p.log.slice(-12).reverse().map(e => h('li', {}, logText(e, p.players))))]
  if (sheet === 'help') return ['Cómo se juega', true, rules()]
  if (sheet === 'costs') return ['Costos', true, COSTS.map(c => {
    const lack = Object.fromEntries(Object.entries(c.cost).map(([k, n]) => [k, n - has(k)]).filter(x => x[1] > 0)), ok = !sum(lack)
    return h('div', { class: `cost${ok ? ' ok' : ''}` }, pieceIcon(c.piece, view.playerId), h('div', {}, h('b', {}, c.name), ' ', h('small', {}, c.gives), costIcons(c.cost), h('small', { class: 'lack' }, ok ? '✓ Tenés los recursos' : `Te falta: ${resText(lack)}`)))
  })]
  return null
}

function render() {
  if (!view) return
  const p = view.public, l = view.legal, self = p.players[view.playerId], opts = online ? options() : []
  if (selected && !opts.some(o => o.at === selected.at && o.id === selected.id && o.label === selected.label)) selected = null
  const turnKey = `${p.turn}-${p.activePlayerId}-${p.phase === 'PRE_ROLL'}`
  if (turnKey !== turnSeen && p.phase === 'PRE_ROLL' && p.activePlayerId === view.playerId && !p.paused) navigator.userActivation?.hasBeenActive && navigator.vibrate?.(120)
  turnSeen = turnKey

  board.update(p.board, opts, selected, o => { selected = o; render() })
  const content = online ? sheetContent() : null
  if (!content && sheet) { sheet = null; draft = {} }
  const offers = p.offers.filter(o => o.from === view.playerId || ((o.to === null || o.to === view.playerId) && !o.rejectedBy.includes(view.playerId)))
  chat.update(p.chat ?? [], p.players, view.playerId, status(opts))
  const unread = chat.unread()
  const btn = (label, a, cls = '') => h('button', { class: cls, onclick: typeof a === 'function' ? a : () => act(a) }, label)
  const scroll = app.querySelector('.sheet')?.scrollTop ?? 0

  mount(app, 
    h('header', {}, badge(view.playerId), h('b', { class: 'name' }, self.name), self.hasGreatCrossing && awardIcon('GREAT_CROSSING'), self.hasCoastGuard && awardIcon('COAST_GUARD'), h('span', { class: 'pv' }, `${view.totalPoints} PV`), p.dice.length > 0 && h('span', { class: 'dice', 'aria-label': `Dados: ${p.dice.join(' y ')}` }, p.dice.map(d => h('i', {}, String(d))))),
    h('p', { class: `status${p.activePlayerId === view.playerId && online && !p.paused && p.phase !== 'LOBBY' ? ' mine' : ''}`, role: 'status' }, status(opts), p.remainingMs != null && view.mustDiscard > 0 && ` (${Math.ceil(p.remainingMs / 1000)} s)`),
    h('div', { class: 'map' }, board.svg),
    online && !p.paused && offers.map(o => o.from === view.playerId
      ? h('div', { class: 'offer' }, h('p', {}, `Ofrecés ${resText(o.give)} por ${resText(o.want)}. Rechazos: ${o.rejectedBy.length}.`), h('div', { class: 'btns' }, btn('Cancelar oferta', { type: 'OFFER_CANCEL', offerId: o.id })))
      : h('div', { class: 'offer' }, h('p', {}, h('b', {}, p.players[o.from].name), ' te propone'), h('div', { class: 'deal' }, h('span', {}, 'Recibís', chips(o.give)), h('span', {}, 'Entregás', chips(o.want))),
        h('div', { class: 'btns' }, h('button', { class: 'main', disabled: !Object.entries(o.want).every(([k, n]) => (view.hand[k] ?? 0) >= n), onclick: () => act({ type: 'OFFER_ACCEPT', offerId: o.id }) }, 'Aceptar'), btn('Rechazar', { type: 'OFFER_REJECT', offerId: o.id })))),
    h('div', { class: 'hand', 'aria-label': 'Tus recursos' }, KINDS.map(k => h('div', { class: view.hand[k] ? '' : 'none', 'data-r': k, vars: { '--c': RES[k].c } }, resIcon(k), h('b', {}, String(view.hand[k] ?? 0)), h('small', {}, RES[k].name)))),
    h('div', { class: 'btns actions' },
      selected && btn(selected.label, selected.action, 'main'),
      l.roll && btn('Tirar los dados', { type: 'ROLL' }, 'main'),
      l.offer && btn('Proponer', () => open('offer')), Object.keys(l.bankRates).length > 0 && btn('Banco', () => open('bank')),
      (l.roll || l.endTurn) && h('button', { class: 'buy', disabled: !l.buyCard, onclick: () => act({ type: 'BUY_CARD' }) }, 'Comprar carta', cardBlock() && h('small', {}, cardBlock())), l.startBuild && btn('Ir a construir', { type: 'START_BUILD' }, 'main'),
      l.endTurn && !l.startBuild && btn('Terminar turno', { type: 'END_TURN' }, selected ? '' : 'main')),
    h('nav', {}, btn(`Cartas (${view.cards.length})`, () => open('cards')), btn('Costos', () => open('costs')), btn('Mesa', () => open('table')), btn('Ayuda', () => open('help')),
      h('button', { id: 'chat', class: unread ? 'main' : '', 'aria-label': unread ? `Chat, ${unread} sin leer` : 'Chat', onclick: () => chat.open() }, unread ? `Chat ${unread > 9 ? '9+' : unread}` : 'Chat')),
    content && h('div', { class: 'veil', onclick: e => { if (content[1] && e.target === e.currentTarget) open(null) } }, h('section', { class: 'sheet', role: 'dialog', 'aria-modal': 'true', 'aria-label': content[0] },
      h('h2', {}, content[0], content[1] && h('button', { class: 'close', 'aria-label': 'Cerrar', onclick: () => open(null) }, '×')), content.slice(2))))
  const sh = app.querySelector('.sheet'); if (sh) sh.scrollTop = scroll
  replay()
}

if (urlCode && seatIn(urlCode)) sit(seatIn(urlCode)); else if (urlCode) me = null
me ? start() : joinScreen()
