import { RES, COLORS, h, s, plural } from './common.js'
const U = 100, INK = '#12303D', DARK = '#0A1E28'
const SYM = {
  REED: ['M-10,16Q-8,-4 -14,-16M0,16V-20M10,16Q8,-2 15,-13', 'M0,-20v9M-14,-16l2,8M15,-13l-3,8'],
  CORAL: ['M0,18V-2M0,8L-13,-4V-14M0,0L12,-9V-18M-13,-4L-20,-8M0,-2V-18'],
  SALT: ['M-16,12L-6,-6L4,12ZM0,4L8,-14L19,12H4'],
  KELP: ['M-9,18Q-19,8 -9,0T-9,-18M7,18Q-3,8 7,0T7,-18', 'M-1,2h.1M16,-6h.1'],
  SLATE: ['M-18,10L-8,2H18L8,10ZM-14,-1L-4,-9H16M-8,-11L0,-17H13'],
}
const TEXTURE = {
  REED: 'M4,0V14', CORAL: 'M2,2l5,5M7,2l-5,5', SALT: 'M4,4h.1M11,11h.1', KELP: 'M0,4q3.5,-4 7,0t7,0', SLATE: 'M0,5H9M5,12H14',
}
const EMBLEM = ['M0,-6L6,5H-6Z', 'M-5,-5H5V5H-5Z', 'M0,-7L6,0L0,7L-6,0Z', 'M-6,0H6M0,-6V6']

export const symbol = (r, x = 0, y = 0, k = 1) => s('g', { transform: `translate(${x},${y}) scale(${k})`, fill: 'none', stroke: INK, 'stroke-width': 4, 'stroke-linecap': 'round', 'stroke-linejoin': 'round' },
  s('path', { d: SYM[r][0] }), SYM[r][1] && s('path', { d: SYM[r][1], 'stroke-width': 8 }))
export const resIcon = r => s('svg', { viewBox: '-24 -24 48 48', class: 'sym', 'aria-hidden': 'true' }, symbol(r))
const emblem = (p, x, y, k) => s('path', { transform: `translate(${x},${y}) scale(${k})`, d: EMBLEM[p], fill: INK, stroke: INK, 'stroke-width': 2.5 })
export const badge = p => s('svg', { viewBox: '-16 -16 32 32', class: 'badge', 'aria-hidden': 'true' }, s('circle', { r: 15, fill: COLORS[p] }), emblem(p, 0, 0, 1.1))

function blob(x, y, k, ph) {
  const p = Array.from({ length: 24 }, (_, i) => {
    const t = Math.PI * i / 12, w = k * U * (.8 + .045 * Math.sin(3 * t + ph) + .035 * Math.sin(5 * t + 2 * ph))
    return [x + w * Math.cos(t), y + w * Math.sin(t)]
  })
  const mid = i => [(p[i % 24][0] + p[(i + 1) % 24][0]) / 2, (p[i % 24][1] + p[(i + 1) % 24][1]) / 2].map(v => v.toFixed(1))
  return `M${mid(0)}` + p.map((_, i) => `Q${p[(i + 1) % 24].map(v => v.toFixed(1))} ${mid(i + 1)}`).join('') + 'Z'
}
function buoy(x, y, n) {
  const pips = 6 - Math.abs(7 - n), c = pips === 5 ? '#D93A1E' : INK, r = 30
  const at = a => `${(x + r * Math.cos(a * Math.PI / 180)).toFixed(1)},${(y + r * Math.sin(a * Math.PI / 180)).toFixed(1)}`
  return s('g', {}, s('circle', { cx: x, cy: y, r: 25, fill: '#FFF9EA' }),
    s('path', { d: Array.from({ length: pips }, (_, i) => `M${at(-83 + i * 72)}A${r},${r} 0 0 1 ${at(-25 + i * 72)}`).join(''), fill: 'none', stroke: c, 'stroke-width': 5 }),
    s('text', { x, y: y + 11, 'text-anchor': 'middle', 'font-size': 31, 'font-weight': 800, fill: c }, String(n)))
}
const shelter = (x, y, p) => s('g', {}, s('path', { transform: `translate(${x},${y}) scale(1.15)`, d: 'M-19,12V6A19,19 0 0 1 19,6V12Z', fill: COLORS[p], stroke: DARK, 'stroke-width': 4, 'stroke-linejoin': 'round' }), emblem(p, x, y + 1, 1))
const lighthouse = (x, y, p) => s('g', {}, s('g', { transform: `translate(${x},${y}) scale(1.15)`, stroke: DARK, 'stroke-width': 4, 'stroke-linejoin': 'round' },
  s('path', { d: 'M0,-27L46,-42V-12ZM0,-27L-46,-42V-12Z', fill: '#FFF1A8', opacity: .55, stroke: 'none' }),
  s('path', { d: 'M-15,18L-8,-18H8L15,18Z', fill: COLORS[p] }), s('rect', { x: -10, y: -34, width: 20, height: 16, rx: 5, fill: '#FFF1A8' })), emblem(p, x, y + 5, .95))
function walkway(a, b, p) {
  const f = .2, d = `M${a.x + (b.x - a.x) * f},${a.y + (b.y - a.y) * f}L${b.x - (b.x - a.x) * f},${b.y - (b.y - a.y) * f}`
  return s('g', {}, s('path', { d, stroke: DARK, 'stroke-width': 20 }), s('path', { d, stroke: COLORS[p], 'stroke-width': 14, 'stroke-dasharray': '9 3' }))
}

export const pieceIcon = (piece, p) => s('svg', { viewBox: '-52 -48 104 74', class: 'piece', 'aria-hidden': 'true' },
  piece === 'WALKWAY' ? walkway({ x: -75, y: -8 }, { x: 75, y: -8 }, p) : piece === 'SHELTER' ? s('g', { transform: 'translate(0,-6) scale(1.4)' }, shelter(0, 0, p)) : piece === 'LIGHTHOUSE' ? lighthouse(0, 3, p)
    : s('g', { transform: 'translate(0,-10) rotate(-8)' }, s('rect', { x: -22, y: -31, width: 44, height: 62, rx: 8, fill: COLORS[p], stroke: DARK, 'stroke-width': 4 }), s('path', { d: 'M-12,8q6,-7 12,0t12,0M-12,-6q6,-7 12,0t12,0', fill: 'none', stroke: INK, 'stroke-width': 4, 'stroke-linecap': 'round' })))
const PIPS = { 1: [0], 2: [-1, 1], 3: [-1, 0, 1], 4: [-1, 1, -2, 2], 5: [-1, 1, -2, 2, 0], 6: [-1, 1, -2, 2, -3, 3] }
const PIP = { 0: [0, 0], '-1': [-13, -13], 1: [13, 13], '-2': [13, -13], 2: [-13, 13], '-3': [-13, 0], 3: [13, 0] }
export const dieFace = n => s('svg', { viewBox: '-28 -28 56 56' }, s('rect', { x: -25, y: -25, width: 50, height: 50, rx: 13, fill: '#FFF9EA', stroke: DARK, 'stroke-width': 3 }),
  PIPS[n].map(i => s('circle', { cx: PIP[i][0], cy: PIP[i][1], r: 5.2, fill: INK })))
const AWARD = { GREAT_CROSSING: ['M-14,7Q0,-11 14,7', 'M-14,7v5M-5,-1v11M5,-1v11M14,7v5'], COAST_GUARD: ['M-14,8L9,-8', 'M9,-13L15,-4M-2,3L2,13M-2,3L-8,13'], MIST: ['M1,1C6,-4 -4,-9 -8,-3C-14,8 3,15 12,7C22,-4 10,-19 -4,-16'] }
export const awardIcon = k => s('svg', { viewBox: '-26 -26 52 52', class: 'medal', 'aria-hidden': 'true' }, s('circle', { r: 23, fill: k === 'MIST' ? '#DCE8F2' : '#FFD884', stroke: DARK, 'stroke-width': 3 }),
  AWARD[k].map((d, i) => s('path', { d, fill: 'none', stroke: INK, 'stroke-width': i ? 3 : 5, 'stroke-linecap': 'round' })))
/** Los dos logros: quién los tiene o cómo se consiguen (V1 y V2). */
export const awards = players => [['GREAT_CROSSING', 'Gran travesía', 'hasGreatCrossing', '5 pasarelas seguidas', o => `${plural(o.crossingLength, 'pasarela', 'pasarelas')}`],
  ['COAST_GUARD', 'Guardia costera', 'hasCoastGuard', 'Primero con 3 Vigías', o => plural(o.lookoutsPlayed, 'Vigía', 'Vigías')]].map(([k, name, has, rule, note]) => {
  const o = players.find(p => p[has])
  return h('div', { class: `award${o ? ' won' : ''}`, 'data-a': k, vars: o && { '--p': COLORS[o.id] } }, awardIcon(k), h('div', {}, h('b', {}, name), h('small', {}, o ? `${o.name} · ${note(o)}` : rule), h('small', { class: 'worth' }, o ? '+2 PV' : 'Libre · 2 PV')))
})
/** Un ícono por unidad, para leer el costo de un vistazo. */
export const costIcons = cost => s2h('span', 'units', Object.entries(cost).flatMap(([r, n]) => Array.from({ length: n }, () => {
  const e = s2h('span', 'unit', [resIcon(r)]); e.style.setProperty('--c', RES[r].c); return e
})), Object.entries(cost).map(([r, n]) => `${n} ${RES[r].name}`).join(', '))
function s2h(tag, cls, kids, label) {
  const e = document.createElement(tag); e.className = cls; e.append(...kids)
  if (label) { e.setAttribute('role', 'img'); e.setAttribute('aria-label', label) }
  return e
}

/** Dibuja el tablero. El mapa fijo se arma una vez; después solo cambian piezas y opciones. */
export function createBoard(label) {
  const fixed = s('g'), live = s('g')
  const svg = s('svg', { viewBox: '-490 -500 980 1000', class: 'board', role: 'img', 'aria-label': label },
    s('defs', {}, Object.entries(TEXTURE).map(([r, d]) => s('pattern', { id: 't' + r, width: 14, height: 14, patternUnits: 'userSpaceOnUse' }, s('path', { d, fill: 'none', stroke: RES[r].d, 'stroke-width': 2.5, 'stroke-linecap': 'round' })))), fixed, live)
  let drawn, targets = [], pick
  svg.addEventListener('click', e => {
    if (!targets.length) return
    const p = new DOMPoint(e.clientX, e.clientY).matrixTransform(svg.getScreenCTM().inverse())
    const near = targets.map(t => [Math.hypot(t.x - p.x, t.y - p.y), t]).sort((a, b) => a[0] - b[0])[0]
    if (near[0] < (near[1].at === 'hex' ? 90 : 60)) pick(near[1])
  })
  return {
    svg,
    /** [options]: { at: 'vertex' | 'edge' | 'hex', id, action, label }. */
    update(b, options = [], selected = null, onPick) {
      const V = b.vertices.map(v => ({ ...v, x: v.x * U, y: v.y * U })), H = b.hexes.map(v => ({ ...v, x: v.x * U, y: v.y * U }))
      const mid = id => { const e = b.edges[id]; return { x: (V[e.a].x + V[e.b].x) / 2, y: (V[e.a].y + V[e.b].y) / 2 } }
      const key = JSON.stringify([b.hexes, b.ports])
      if (key !== drawn) {
        drawn = key
        fixed.replaceChildren(
          ...b.ports.map(p => {
            const m = mid(p.edgeId), L = Math.hypot(m.x, m.y), x = m.x * (1 + 44 / L), y = m.y * (1 + 44 / L), e = b.edges[p.edgeId]
            return s('g', {}, [e.a, e.b].map(v => s('path', { d: `M${V[v].x},${V[v].y}L${x},${y}`, stroke: '#F3D9A0', 'stroke-width': 4, 'stroke-dasharray': '2 7', 'stroke-linecap': 'round' })),
              s('rect', { x: x - 30, y: y - 21, width: 60, height: 42, rx: 21, fill: p.resource ? RES[p.resource].c : '#F3D9A0', stroke: DARK, 'stroke-width': 3 }),
              p.resource ? symbol(p.resource, x, y, .75) : s('text', { x, y: y + 9, 'text-anchor': 'middle', 'font-size': 25, 'font-weight': 800, fill: INK }, '3:1'))
          }),
          ...H.map((x, i) => {
            const c = x.resource ? RES[x.resource] : { c: '#C9A66B', d: '#9C7C47' }
            return s('g', { 'data-k': 'h' + x.id },
              s('path', { d: 'M' + [0, 1, 2, 3, 4, 5].map(k => `${x.x + U * Math.cos(k * Math.PI / 3)},${x.y + U * Math.sin(k * Math.PI / 3)}`).join('L') + 'Z', fill: '#113747', stroke: '#3C7285', 'stroke-width': 2.5, 'stroke-dasharray': '3 7' }),
              s('path', { d: blob(x.x, x.y, 1, i), fill: c.d }), s('path', { d: blob(x.x, x.y, .88, i), fill: c.c }),
              x.resource && s('path', { d: blob(x.x, x.y, .88, i), fill: `url(#t${x.resource})`, opacity: .3 }),
              s('path', { d: blob(x.x, x.y, .66, i + .5), fill: 'none', stroke: c.d, 'stroke-width': 2.5, opacity: .6 }),
              x.resource && symbol(x.resource, x.x, x.y - 35, .95), x.number && buoy(x.x, x.y + 21, x.number))
          }))
      }
      const at = { vertex: id => V[id], edge: mid, hex: id => H[id] }
      targets = options.map(o => ({ ...o, x: at[o.at](o.id).x, y: at[o.at](o.id).y })); pick = onPick
      svg.classList.toggle('picking', targets.length > 0)
      const m = H[b.mistHexId]
      live.replaceChildren(
        s('g', { 'data-k': 'mist' }, s('g', { transform: `translate(${m.x},${m.y})` }, s('circle', { r: 68, fill: '#DCE8F2', opacity: .5 }),
          s('path', { transform: m.number ? 'translate(0,-36) scale(.62)' : '', d: 'M4,2C14,-8 -6,-20 -16,-6C-30,16 6,34 26,16C50,-8 22,-46 -10,-42C-44,-36 -52,8 -34,32', fill: 'none', stroke: '#F7FBFF', 'stroke-width': 9, 'stroke-linecap': 'round' }), m.number && buoy(0, 21, m.number))),
        ...b.edges.filter(e => e.owner != null).map(e => s('g', { 'data-k': 'e' + e.id }, walkway(V[e.a], V[e.b], e.owner))),
        ...V.filter(v => v.building).sort((a, c) => a.y - c.y).map(v => s('g', { 'data-k': 'v' + v.id }, (v.building === 'SHELTER' ? shelter : lighthouse)(v.x, v.y, v.owner))),
        ...targets.map(t => {
          const on = selected && selected.at === t.at && selected.id === t.id
          return s('circle', { cx: t.x, cy: t.y, r: t.at === 'hex' ? 72 : t.at === 'edge' ? 13 : 19, class: `target ${t.at}${on ? ' on' : ''}` })
        }))
    },
  }
}
