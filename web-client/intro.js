// Bienvenida de la TV: la bruma se abre, aparece el título mientras se encienden los faros y queda la foto de fondo.
import { h } from './common.js'

const TITLE_AT = 4.6 // segundos: las islas ya están a la vista
let done = location.hash === '#menu', video, timer // al volver de las instrucciones no se repite
if (done) history.replaceState(null, '', location.pathname)
const root = document.body

function reveal() {
  if (done) return
  done = true; clearTimeout(timer)
  root.classList.remove('intro'); root.dispatchEvent(new Event('intro-end'))
}
const drop = () => { video?.remove(); video = null }
/** Cualquier tecla o toque saltea el video, sin apretar nada del menú que está por aparecer. */
function skip(e) { if (!done && root.classList.contains('intro')) { e.preventDefault(); e.stopImmediatePropagation(); reveal() } }
for (const t of ['keydown', 'click']) addEventListener(t, skip, { capture: true })

/** Muestra el fondo; el video corre una sola vez por carga de la página. */
export function welcome() {
  root.classList.add('welcome')
  if (done || video) return
  if (matchMedia('(prefers-reduced-motion: reduce)').matches) return reveal()
  root.classList.add('intro')
  video = h('video', { src: '/assets/bienvenida.mp4', preload: 'auto', playsinline: true, 'aria-hidden': 'true' })
  video.muted = true // sin esto los navegadores no lo arrancan solo
  video.addEventListener('timeupdate', () => { if (video?.currentTime >= TITLE_AT) reveal() })
  video.addEventListener('ended', () => { reveal(); video?.classList.add('gone'); setTimeout(drop, 1500) })
  const fail = () => { drop(); reveal() }
  video.addEventListener('error', fail)
  document.getElementById('scene').append(video)
  timer = setTimeout(() => video?.currentTime > 0 ? timer = setTimeout(reveal, 6000) : fail(), 4000) // red lenta o TV sin video
  video.play()?.catch(fail)
}
export function leave() { root.classList.remove('welcome'); reveal(); drop() }
