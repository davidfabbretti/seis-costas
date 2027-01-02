// Animaciones de TV y celular. Se deducen comparando el estado anterior con el nuevo; nunca frenan el juego.
// Las pantallas se redibujan enteras en cada cambio: lo que vuela o se superpone va en una capa aparte (#fx),
// y los efectos sobre elementos de la pantalla se retoman donde iban con replay().
import { RES, COLORS, CARDS, h, toast, resText } from './common.js'
import { resIcon, badge, pieceIcon, awardIcon, dieFace } from './board.js'

const ROLL_MS = 900, FLY_MS = 750
/** Lo que dura el cartel del ganador. */
const WIN_MS = 4000
const calm = matchMedia('(prefers-reduced-motion: reduce)')
const layer = document.body.appendChild(h('div', { id: 'fx', 'aria-hidden': 'true' }))
let effects = []
const applied = new WeakMap(), banners = []
let showing = false

const find = sel => sel && document.querySelector('#app ' + sel)
const center = el => { const r = el.getBoundingClientRect(); return { x: r.x + r.width / 2, y: r.y + r.height / 2 } }
const later = (ms, f) => setTimeout(() => { if (!document.hidden) f() }, ms)
function run(el, frames, options) {
  layer.append(el)
  const a = el.animate(frames, { fill: 'both', ...options })
  a.onfinish = a.oncancel = () => el.remove()
}

/** Efecto sobre elementos de la pantalla, aunque se redibujen en el medio. */
function effect(sel, frames, duration, delay = 0, id = '') {
  // Con «reducir movimiento» queda solo el cambio de color, si lo hay.
  if (calm.matches) frames = frames.filter(f => f.boxShadow).map(({ transform, ...f }) => f)
  if (frames.length) effects.push({ sel, frames, start: performance.now(), end: performance.now() + delay + duration, options: { id, duration, delay, easing: 'ease-out', fill: 'backwards' } })
}
export function replay() {
  const now = performance.now()
  effects = effects.filter(e => e.end > now)
  for (const e of effects) for (const el of document.querySelectorAll('#app ' + e.sel)) {
    const done = applied.get(el) ?? applied.set(el, new Set()).get(el)
    if (done.has(e)) continue
    done.add(e); el.animate(e.frames, e.options).currentTime = now - e.start
  }
}
const POP = [{ transform: 'scale(1)' }, { transform: 'scale(1.28)' }, { transform: 'scale(.94)' }, { transform: 'scale(1)' }]
const DIP = [{ transform: 'none' }, { transform: 'translateX(-5px) rotate(-3deg)' }, { transform: 'translateX(5px) rotate(3deg)' }, { transform: 'none' }]
// Casilleros de la mano: recibir (destello blanco y salto) y robo (sacudón rojo). Gastar usa DIP, más discreto.
const ring = (w, c) => `0 0 0 ${w}px ${c}, 0 0 ${w * 5}px ${w}px ${c}`
const GOT = [
  { transform: 'scale(1)', boxShadow: ring(0, '#fff'), opacity: 1 }, { transform: 'scale(1.3) translateY(-10px)', boxShadow: ring(5, '#fff'), opacity: 1, offset: .22 },
  { transform: 'scale(.93)', boxShadow: ring(4, '#fff'), opacity: 1, offset: .45 }, { transform: 'scale(1.1)', boxShadow: ring(4, '#fff'), opacity: 1, offset: .62 }, { transform: 'scale(1)', boxShadow: ring(0, '#fff') },
]
const SPIN = [{ transform: 'rotate(0) scale(1)' }, { transform: 'rotate(-25deg) scale(1.3)', offset: .25 }, { transform: 'rotate(360deg) scale(1.3)', offset: .75 }, { transform: 'rotate(360deg) scale(1)' }]
const RED = '#FF4B33'
const ROBBED = [0, -10, 10, -9, 9, -7, 6, 0].map((x, i, l) => ({ transform: `translateX(${x}px) rotate(${x / 2}deg)`, boxShadow: ring(i === l.length - 1 ? 0 : 5, RED), opacity: 1 }))
const DROP = [{ transform: 'translateY(-60px) scale(1.5)', opacity: 0 }, { transform: 'translateY(0) scale(1.1,.85)', opacity: 1, offset: .6 }, { transform: 'none', opacity: 1 }]

function fly(icon, color, from, to, delay) {
  later(delay, () => {
    const a = find(from) ?? find('.map'), b = find(to) ?? find('.map')
    if (calm.matches || !a || !b || a === b || find('.sheet') || layer.childElementCount > 40) return
    const p = center(a), q = center(b), el = h('div', { class: 'fly', vars: { '--c': color } }, icon)
    const at = (x, y, k) => `translate(${x}px,${y}px) translate(-50%,-50%) scale(${k})`
    run(el, [
      { transform: at(p.x, p.y, .3), opacity: 0 }, { transform: at(p.x, p.y - 26, 1.25), opacity: 1, offset: .25, easing: 'ease-in-out' },
      { transform: at((p.x + q.x) / 2, Math.min(p.y, q.y) - 20 + Math.abs(p.y - q.y) / 3, 1.1), offset: .65 }, { transform: at(q.x, q.y, .55), opacity: .9 },
    ], { duration: FLY_MS })
  })
}
function float(sel, text, delay) {
  later(delay, () => {
    const el = find(sel); if (!el || find('.sheet')) return
    const p = center(el), at = y => calm.matches ? `translate(${p.x}px,${p.y - 40}px) translate(-50%,-50%)` : `translate(${p.x}px,${p.y + y}px) translate(-50%,-50%)`
    run(h('b', { class: `plus${text[0] === '+' ? '' : ' minus'}` }, text), [{ transform: at(-14), opacity: 0 }, { transform: at(-38), opacity: 1, offset: .25 }, { transform: at(-46), opacity: 1, offset: .75 }, { transform: at(-62), opacity: 0 }], { duration: 1300 })
  })
}
function rollDice(dice) {
  const map = find('.map'); if (!map || calm.matches) return
  layer.querySelector('.roll')?.remove()
  const p = center(map), faces = dice.map(() => h('div', { class: 'die' }, dieFace(1))), sum = h('b', {}, String(dice[0] + dice[1]))
  const box = h('div', { class: 'roll', vars: { left: p.x + 'px', top: p.y + 'px' } }, faces, sum)
  faces.forEach((f, i) => {
    const side = i ? 1 : -1
    f.animate([{ transform: `translate(${side * 190}px,-170px) rotate(${side * 540}deg)` }, { transform: `translate(${side * 60}px,24px) rotate(${side * 220}deg)`, offset: .45 }, { transform: `translate(${side * 20}px,-46px) rotate(${side * 90}deg)`, offset: .7 }, { transform: 'none' }], { duration: ROLL_MS, easing: 'linear' })
    const t = setInterval(() => f.replaceChildren(dieFace(1 + Math.floor(Math.random() * 6))), 90)
    setTimeout(() => { clearInterval(t); f.replaceChildren(dieFace(dice[i])) }, ROLL_MS - 80)
  })
  sum.animate([{ transform: 'scale(0)' }, { transform: 'scale(1.35)', offset: .6 }, { transform: 'scale(1)' }], { duration: 350, delay: ROLL_MS, fill: 'backwards' })
  run(box, [{ opacity: 1 }, { opacity: 1, offset: .88 }, { opacity: 0 }], { duration: ROLL_MS + 1000 })
}
/** Carteles de a uno; si se juntan muchos, se descartan los menos importantes. */
function banner(icon, title, text, color, { delay = 0, ms = 1700, big = false } = {}) {
  later(delay, () => {
    if (banners.length > 2) { const i = banners.findIndex(b => !b.big); if (i < 0 && !big) return; banners.splice(Math.max(i, 0), 1) }
    banners.push({ icon, title, text, color, ms, big }); nextBanner()
  })
}
/** El festejo no espera a los carteles anteriores. */
function clearBanners() { banners.length = 0; layer.querySelectorAll('.banner').forEach(x => x.remove()); showing = false }
function nextBanner() {
  const map = find('.map'), b = !showing && banners.shift()
  if (!b) return
  if (!map) { banners.length = 0; return }
  showing = true
  const r = map.getBoundingClientRect(), move = !calm.matches
  const el = h('div', { class: `banner${b.big ? ' big' : ''}`, vars: { '--c': b.color, left: r.x + r.width / 2 + 'px', top: r.y + r.height * .2 + 'px' } }, b.icon, h('div', {}, h('b', {}, b.title), b.text && h('small', {}, b.text)))
  const at = k => `translate(-50%,-50%) scale(${move ? k : 1})`
  run(el, [{ transform: at(.5), opacity: 0 }, { transform: at(1.06), opacity: 1, offset: .12 }, { transform: at(1), opacity: 1, offset: .2 }, { transform: at(1), opacity: 1, offset: .88 }, { transform: at(.9), opacity: 0 }], { duration: b.ms })
  setTimeout(() => { showing = false; nextBanner() }, b.ms)
}
/** Clips de la TV por suceso y jugador (docs/diseno/animaciones/prompts.md). Donde falta uno queda la animación de siempre. */
const clips = name => ['ambar', 'magenta', 'turquesa', 'hueso'].map(c => `${name}-${c}.mp4`)
const CLIPS = { WALKWAY: clips('pasarela'), SHELTER: clips('refugio'), LIGHTHOUSE: clips('faro'), GREAT_CROSSING: clips('travesia'), COAST_GUARD: clips('guardia'), WIN: clips('victoria'), LOOKOUT: clips('vigia'), MIST: ['bruma.mp4'] }
/** Los más frecuentes ceden el lugar a los que siguen en la lista; los que no están, a ninguno. */
const YIELD = ['MIST', 'WALKWAY', 'SHELTER', 'LOOKOUT']
const rank = src => { const i = YIELD.findIndex(k => CLIPS[k].includes(src)); return i < 0 ? YIELD.length : i }
const CLIP_WAIT = 2000 // si tarda más en arrancar, la jugada ya pasó y no se muestra
let clip, after, partyEnd = 0
/** Lo saca sin seguir con lo que venía después. */
export function dropClip() { clip?.remove(); clip = after = null }
function endClip() { const f = after, seen = clip?.classList.contains('on'); dropClip(); f?.(seen) }
/** El festejo del ganador sigue en pantalla: su video o su cartel. */
export const cheering = () => !!clip || performance.now() < partyEnd
/** Tapa la pantalla lo que dura el video, sin frenar el juego. Una tecla o un toque lo saltea. [then] corre al terminar, también si no hay video: recibe si se llegó a ver. Cede el lugar a uno de más [rank]. */
function showClip(src, icon, text, then) {
  if (src && clip && rank(src) > clip.rank) dropClip()
  if (!src || clip || calm.matches) return then?.()
  const v = h('video', { src: '/assets/' + src, preload: 'auto', playsinline: true }), el = h('div', { class: 'clip' }, v, h('p', {}, icon, h('b', {}, text)))
  el.rank = rank(src)
  const drop = () => { if (clip === el) endClip() }
  const leave = () => { if (clip === el) el.animate([{ opacity: 1 }, { opacity: 0 }], { duration: 300, fill: 'forwards' }).onfinish = drop }
  v.addEventListener('playing', () => { el.classList.add('on'); setTimeout(drop, 14000) }, { once: true }) // el más largo dura 10 s; red de seguridad si se cuelga a mitad
  v.addEventListener('ended', leave); v.addEventListener('error', drop)
  setTimeout(() => el.classList.contains('on') || drop(), CLIP_WAIT)
  after = then; layer.append(clip = el)
  // Con sonido. La app de Android TV lo permite siempre; un navegador, recién después de una tecla o un toque: si lo bloquea, va mudo.
  v.play()?.catch(e => { if (e.name !== 'NotAllowedError' || clip !== el) return drop(); v.muted = true; v.play().catch(drop) })
}
for (const t of ['keydown', 'click']) addEventListener(t, e => { if (clip?.classList.contains('on')) { e.preventDefault(); e.stopImmediatePropagation(); endClip() } }, { capture: true })
function confetti(color) {
  if (calm.matches) return
  for (let i = 0; i < 36; i++) {
    const x = Math.random() * innerWidth, turn = Math.random() * 900
    run(h('i', { class: 'bit', vars: { '--c': i % 3 ? Object.values(RES)[i % 5].c : color } }), [
      { transform: `translate(${x}px,-30px) rotate(0deg)` }, { transform: `translate(${x + Math.random() * 160 - 80}px,${innerHeight + 30}px) rotate(${turn}deg)` },
    ], { duration: 1800 + Math.random() * 1500, delay: Math.random() * 900, easing: 'ease-in' })
  }
}

/** Sucesos que están en el registro nuevo y no en el anterior. El registro es una ventana que se va corriendo. */
function news(before, after) {
  const a = before.map(e => JSON.stringify(e)), b = after.map(e => JSON.stringify(e))
  for (let k = 0; k <= b.length; k++) {
    const keep = b.length - k
    if (keep <= a.length && b.slice(0, keep).every((x, i) => x === a[a.length - keep + i])) return after.slice(keep)
  }
  return after
}
/** Islotes que le dieron [res] a [p] con esta tirada. Un faro cuenta doble. */
function sources(board, p, res, number) {
  return board.hexes.filter(x => x.number === number && x.resource === res && x.id !== board.mistHexId).flatMap(x =>
    board.vertices.filter(v => v.owner === p && Math.hypot(v.x - x.x, v.y - x.y) < 1.1).flatMap(v => Array(v.building === 'LIGHTHOUSE' ? 2 : 1).fill(`[data-k="h${x.id}"]`)))
}

/** [prev] y [next] son vistas de la TV o del celular; sin [prev] (primera vista o reconexión) no se anima nada. */
export function play(prev, next) {
  if (!prev || document.hidden) return
  const a = prev.public ?? prev, b = next.public ?? next, me = next.playerId, phone = me !== undefined
  if (a.phase === 'LOBBY' || a.phase === 'GAME_OVER' || b.turn < a.turn) return
  const spot = (p, r) => phone ? p === me ? `[data-r="${r}"]` : null : `[data-p="${p}"] .badge`
  const events = news(a.log, b.log), rolled = events.find(e => e.kind === 'ROLL'), land = rolled ? ROLL_MS + 100 : 0
  const name = p => b.players[p].name, mine = p => phone && p === me
  const send = (icons, from, to, start, toSel) => icons.slice(0, 6).forEach(([icon, color, src], i) => { fly(icon, color, src ?? from, to, start + i * 110); if (toSel) effect(toSel, POP, 380, start + i * 110 + FLY_MS - 60) })
  const icons = r => Object.entries(r).flatMap(([k, n]) => Array.from({ length: n }, () => [k, resIcon(k), RES[k].c]))
  const hidden = n => Array.from({ length: n }, () => [null, h('b', {}, '?'), '#DCE8F2'])

  const won = events.some(e => e.kind === 'WIN') // el festejo va primero

  if (rolled) {
    if (b.dice.length) rollDice(b.dice)
    effect('.dice', [{ opacity: 0 }, { opacity: 0 }], ROLL_MS); effect('.dice', POP, 400, ROLL_MS)
    if (rolled.amount !== 7) for (const x of b.board.hexes) if (x.number === rolled.amount && x.id !== b.board.mistHexId) effect(`[data-k="h${x.id}"]`, [{ transform: 'scale(1)' }, { transform: 'scale(1.1)' }, { transform: 'scale(1)' }], 600, ROLL_MS)
    if (rolled.amount === 7) later(ROLL_MS + 200, () => showClip(phone ? null : CLIPS.MIST[0], awardIcon('MIST'), '¡Siete! Se mueve la Bruma', seen => seen || banner(awardIcon('MIST'), '¡Siete!', 'Se mueve la Bruma', '#DCE8F2')))
  }
  for (const e of events) {
    if (e.kind === 'GAIN' && (!phone || mine(e.actor))) {
      for (const [r, n] of Object.entries(e.resources)) {
        const from = rolled ? sources(b.board, e.actor, r, rolled.amount) : []
        send(icons({ [r]: n }).map(([, i, c], j) => [i, c, from[j]]), null, spot(e.actor, r), land, phone ? null : `[data-p="${e.actor}"] .badge`)
      }
    }
    if ((e.kind === 'STEAL' || e.kind === 'TOLL') && (!phone || mine(e.actor) || mine(e.target))) {
      const what = Object.keys(e.resources).length ? icons(e.resources) : hidden(e.amount ?? 1)
      what.slice(0, 6).forEach(([r, i, c], j) => fly(i, c, spot(e.target, r), spot(e.actor, r), j * 110))
      if (!phone) effect(`[data-p="${e.target}"]`, DIP, 400)
    }
    if (e.kind === 'TRADE' && !phone) for (const [x, y] of [[e.actor, e.target], [e.target, e.actor]]) { fly(h('b', {}, '⇄'), COLORS[x], spot(x), spot(y), 0); effect(`[data-p="${y}"] .badge`, POP, 400, FLY_MS) }
    if (e.kind === 'BUY_CARD' && !phone) { fly(pieceIcon('CARD', e.actor), 'transparent', null, spot(e.actor), 0); effect(`[data-p="${e.actor}"] .badge`, POP, 400, FLY_MS) }
    if (e.kind.startsWith('PLAY_')) {
      const card = e.kind.slice(5)
      showClip(phone || won ? null : CLIPS[card]?.[e.actor], badge(e.actor), `${name(e.actor)} jugó ${CARDS[card][0]}`, seen => seen || banner(pieceIcon('CARD', e.actor), CARDS[card][0], mine(e.actor) ? 'Jugaste la carta' : `La jugó ${name(e.actor)}`, COLORS[e.actor]))
    }
    if (e.kind === 'GREAT_CROSSING' || e.kind === 'COAST_GUARD') {
      const title = e.kind === 'COAST_GUARD' ? 'Guardia costera' : 'Gran travesía'
      showClip(phone || won ? null : CLIPS[e.kind][e.actor], badge(e.actor), `${name(e.actor)} ganó la ${title}`, () => {
        banner(awardIcon(e.kind), title, `${mine(e.actor) ? '¡Es tuya!' : 'Es de ' + name(e.actor)} +2 PV`, COLORS[e.actor], { big: true, ms: 2600 })
        effect(`[data-a="${e.kind}"]`, POP, 700, 300); replay()
      })
    }
    if (e.kind === 'WIN') {
      const title = mine(e.actor) ? '¡Ganaste!' : `¡Ganó ${name(e.actor)}!`
      dropClip()
      showClip(phone ? null : CLIPS.WIN[e.actor], badge(e.actor), title, () => {
        partyEnd = performance.now() + WIN_MS
        later(0, clearBanners); banner(badge(e.actor), title, `${e.amount} puntos de victoria`, COLORS[e.actor], { big: true, ms: WIN_MS }); confetti(COLORS[e.actor])
      })
    }
  }
  // Fichas nuevas y la Bruma, por diferencia de tablero.
  b.board.vertices.forEach((v, i) => {
    if (v.building === a.board.vertices[i]?.building) return
    effect(`[data-k="v${v.id}"]`, DROP, 520)
    if (!phone && !won && v.building === 'LIGHTHOUSE') showClip(CLIPS.LIGHTHOUSE[v.owner], badge(v.owner), `${name(v.owner)} construyó un faro`)
    if (!phone && !won && v.building === 'SHELTER') showClip(CLIPS.SHELTER[v.owner], badge(v.owner), `${name(v.owner)} ${a.phase.startsWith('SETUP') ? 'fundó' : 'construyó'} un refugio`)
  })
  b.board.edges.forEach((x, i) => {
    if (x.owner === a.board.edges[i]?.owner) return
    effect(`[data-k="e${x.id}"]`, DROP, 520)
    if (!phone && !won && x.owner != null) showClip(CLIPS.WALKWAY[x.owner], badge(x.owner), `${name(x.owner)} construyó una pasarela`)
  })
  if (a.board.mistHexId !== b.board.mistHexId) {
    const o = a.board.hexes[a.board.mistHexId], n = b.board.hexes[b.board.mistHexId]
    effect('[data-k="mist"]', [{ transform: `translate(${(o.x - n.x) * 100}px,${(o.y - n.y) * 100}px) rotate(-200deg)` }, { transform: 'none' }], 900)
  }
  if (phone) {
    // Lo que me sacaron: un robo de la Bruma o un Tributo del mar.
    const thefts = events.filter(e => (e.kind === 'STEAL' || e.kind === 'TOLL') && mine(e.target)), lost = Object.assign({}, ...thefts.map(e => e.resources))
    for (const e of thefts) {
      const [r] = Object.keys(e.resources), text = `${name(e.actor)} te robó ${resText(e.resources)}`
      if (find('.sheet')) toast(text)
      else banner(h('div', { class: 'tile', vars: { '--c': RES[r].c } }, resIcon(r)), '¡Te robaron!', text, RED, { ms: 2200 })
      if (navigator.userActivation?.hasBeenActive) navigator.vibrate?.([90, 60, 90])
    }
    for (const r of Object.keys(RES)) {
      const d = (next.hand[r] ?? 0) - (prev.hand[r] ?? 0), arrive = d > 0 ? land + FLY_MS - 60 : 0
      if (!d) continue
      if (d > 0) { effect(`[data-r="${r}"]`, GOT, 1000, arrive, 'recibir'); effect(`[data-r="${r}"] .sym`, SPIN, 900, arrive) }
      else if (lost[r]) effect(`[data-r="${r}"]`, ROBBED, 1000, 0, 'robo')
      else effect(`[data-r="${r}"]`, DIP, 450)
      float(`[data-r="${r}"]`, d > 0 ? `+${d}` : `−${-d}`, arrive)
    }
    if (next.totalPoints > prev.totalPoints) effect('.pv', POP, 600)
    for (const c of next.cards) if (!prev.cards.some(x => x.id === c.id)) banner(pieceIcon('CARD', me), CARDS[c.kind][0], 'Tu carta nueva', COLORS[me], { ms: 2200 })
    if (b.phase === 'PRE_ROLL' && b.activePlayerId === me && (a.phase !== 'PRE_ROLL' || a.activePlayerId !== me) && a.turn !== b.turn) banner(badge(me), '¡Tu turno!', 'Tirá los dados', COLORS[me], { ms: 1300 })
  } else b.players.forEach((p, i) => { if (p.publicPoints > a.players[i].publicPoints) effect(`[data-p="${p.id}"] strong`, POP, 700) })
  replay()
}
