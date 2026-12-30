// Evita el protector de pantalla de la TV mientras se juega.
// La forma oficial (wakeLock) solo existe con https; en la red local lo logra un video mudo y casi transparente:
// los navegadores no apagan la pantalla mientras ven uno que ocupa buena parte de ella.
import { h } from './common.js'

let on = false, lock, video
async function apply() {
  const want = on && !document.hidden
  if (want) {
    if (!video) {
      video = h('video', { id: 'awake', src: '/assets/quieto.mp4', loop: true, playsinline: true, 'aria-hidden': 'true' })
      video.muted = true
      document.body.prepend(video)
    }
    if (video.paused) video.play()?.catch(() => {})
    if (!lock && navigator.wakeLock) try {
      const l = lock = await navigator.wakeLock.request('screen')
      l.addEventListener('release', () => { if (lock === l) lock = null })
      if (!on) { lock = null; l.release() }
    } catch { lock = null } // batería baja o sin permiso: queda el video
  } else { video?.pause(); lock?.release(); lock = null }
}
/** Mantiene la pantalla encendida, o deja que la TV descanse. */
export function awake(value) {
  if (value !== on) window.SeisCostasApp?.postMessage(JSON.stringify({ type: 'awake', on: value })) // app de Android TV
  if (value !== on || value && video?.paused) { on = value; apply() }
}
document.addEventListener('visibilitychange', apply)
