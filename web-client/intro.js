// Bienvenida de la TV: se presenta HD Soluciones mientras carga el video; después la bruma se abre, aparece el título mientras se encienden los faros y queda la foto de fondo.
// Mientras el menú sigue abierto, cada tanto la bruma vuelve (el mismo video al revés) y se abre otra vez.
import { h } from './common.js'

const TITLE_AT = 4.6 // segundos: las islas ya están a la vista
const REST = 20_000 // con los faros encendidos, antes de volver
let done = location.hash === '#menu', timer, cycle // al volver de las instrucciones no se repite
if (done) history.replaceState(null, '', location.pathname)
const root = document.body, scene = document.getElementById('scene'), still = matchMedia('(prefers-reduced-motion: reduce)')
/** Se cumple cuando el logo empieza a irse, o antes si alguien lo saltea. */
const logo = document.getElementById('hd'); let logoOut
const logoDone = new Promise(r => { logoOut = r })
const noLogo = () => { logo?.remove(); logoOut() }
const fade = logo?.getAnimations().find(a => a.animationName === 'hd-out')
if (done || !fade) noLogo()
else { setTimeout(logoOut, Math.max(0, fade.effect.getComputedTiming().delay - (fade.currentTime ?? 0))); fade.onfinish = noLogo }
const videos = () => [...scene.querySelectorAll('video')]

function reveal() {
  if (done) return
  done = true; clearTimeout(timer)
  root.classList.remove('intro'); root.dispatchEvent(new Event('intro-end'))
}
const drop = () => { clearTimeout(cycle); cycle = null; videos().forEach(v => v.remove()) }
/** Cualquier tecla o toque saltea el video, sin apretar nada del menú que está por aparecer. */
function skip(e) { if (!done && root.classList.contains('intro')) { e.preventDefault(); e.stopImmediatePropagation(); noLogo(); reveal() } }
for (const t of ['keydown', 'click']) addEventListener(t, skip, { capture: true })

/** Pone un video encima de lo que haya. Si falla o se cuelga queda la foto y no se insiste. */
function clip(src, then) {
  const under = videos(), v = h('video', { src: '/assets/' + src, preload: 'auto', playsinline: true, 'aria-hidden': 'true', class: done && 'gone' })
  const fail = () => logoDone.then(() => { if (v.isConnected) { drop(); reveal() } })
  v.muted = done // suena solo la entrada; el bucle del menú va mudo
  v.addEventListener('playing', () => { v.classList.remove('gone'); setTimeout(() => under.forEach(x => x.remove()), 1500) }, { once: true })
  v.addEventListener('ended', () => v.isConnected && then(v))
  v.addEventListener('error', fail)
  scene.append(v)
  logoDone.then(() => {
    setTimeout(() => v.currentTime > 0 || fail(), done ? 10_000 : 4000) // red lenta o TV sin video
    // La app de Android TV permite el sonido; un navegador suele bloquearlo hasta que se toca algo: entonces va mudo.
    v.play()?.catch(e => { if (e.name !== 'NotAllowedError' || v.muted) return fail(); v.muted = true; v.play().catch(fail) })
  })
  return v
}
function rest(v) {
  reveal(); v?.classList.add('gone'); setTimeout(() => v?.remove(), 1500)
  if (!still.matches) cycle = setTimeout(() => clip('regreso.mp4', () => clip('bienvenida.mp4', rest)), REST)
}

/** Al volver de otra página, el navegador puede recuperar esta tal como estaba pero con el video en pausa: sigue, mudo. */
addEventListener('pageshow', e => { if (e.persisted) for (const v of videos()) if (v.paused && !v.ended) { v.muted = true; v.play().catch(() => {}) } })

/** Muestra el fondo; la entrada corre una sola vez por carga de la página. */
export function welcome() {
  root.classList.add('welcome')
  if (cycle || videos().length) return
  if (still.matches) return void logoDone.then(reveal)
  if (done) return rest()
  root.classList.add('intro')
  const v = clip('bienvenida.mp4', rest)
  v.addEventListener('timeupdate', () => { if (v.currentTime >= TITLE_AT) reveal() })
  logoDone.then(() => { if (!done) timer = setTimeout(reveal, 10_000) })
}
export function leave() { root.classList.remove('welcome'); noLogo(); reveal(); drop() }
