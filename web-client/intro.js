// Bienvenida de la TV: la bruma se abre, aparece el título mientras se encienden los faros y queda la foto de fondo.
// Mientras el menú sigue abierto, cada tanto la bruma vuelve (el mismo video al revés) y se abre otra vez.
import { h } from './common.js'

const TITLE_AT = 4.6 // segundos: las islas ya están a la vista
const REST = 20_000 // con los faros encendidos, antes de volver
let done = location.hash === '#menu', timer, cycle // al volver de las instrucciones no se repite
if (done) history.replaceState(null, '', location.pathname)
const root = document.body, scene = document.getElementById('scene'), still = matchMedia('(prefers-reduced-motion: reduce)')
const videos = () => [...scene.querySelectorAll('video')]

function reveal() {
  if (done) return
  done = true; clearTimeout(timer)
  root.classList.remove('intro'); root.dispatchEvent(new Event('intro-end'))
}
const drop = () => { clearTimeout(cycle); cycle = null; videos().forEach(v => v.remove()) }
/** Cualquier tecla o toque saltea el video, sin apretar nada del menú que está por aparecer. */
function skip(e) { if (!done && root.classList.contains('intro')) { e.preventDefault(); e.stopImmediatePropagation(); reveal() } }
for (const t of ['keydown', 'click']) addEventListener(t, skip, { capture: true })

/** Pone un video encima de lo que haya. Si falla o se cuelga queda la foto y no se insiste. */
function clip(src, then) {
  const under = videos(), v = h('video', { src: '/assets/' + src, preload: 'auto', playsinline: true, 'aria-hidden': 'true', class: done && 'gone' })
  const fail = () => { if (v.isConnected) { drop(); reveal() } }
  v.muted = true // sin esto los navegadores no lo arrancan solo
  v.addEventListener('playing', () => { v.classList.remove('gone'); setTimeout(() => under.forEach(x => x.remove()), 1500) }, { once: true })
  v.addEventListener('ended', () => v.isConnected && then(v))
  v.addEventListener('error', fail)
  scene.append(v)
  setTimeout(() => v.currentTime > 0 || fail(), done ? 10_000 : 4000) // red lenta o TV sin video
  v.play()?.catch(fail)
  return v
}
function rest(v) {
  reveal(); v?.classList.add('gone'); setTimeout(() => v?.remove(), 1500)
  if (!still.matches) cycle = setTimeout(() => clip('regreso.mp4', () => clip('bienvenida.mp4', rest)), REST)
}

/** Muestra el fondo; la entrada corre una sola vez por carga de la página. */
export function welcome() {
  root.classList.add('welcome')
  if (cycle || videos().length) return
  if (still.matches) return reveal()
  if (done) return rest()
  root.classList.add('intro')
  const v = clip('bienvenida.mp4', rest)
  v.addEventListener('timeupdate', () => { if (v.currentTime >= TITLE_AT) reveal() })
  timer = setTimeout(reveal, 10_000)
}
export function leave() { root.classList.remove('welcome'); reveal(); drop() }
