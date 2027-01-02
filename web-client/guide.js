// Página de lectura (/instrucciones y /app): título, «Volver» y el control de la TV.
import { h, mount, credit } from './common.js'

export function guide(title, ...content) {
  const back = h('a', { class: 'button', href: '/', onclick: e => { if (history.length > 1) { e.preventDefault(); history.back() } } }, 'Volver')
  mount(document.getElementById('app'), h('header', {}, h('h1', {}, title), back), content, credit())
  const stops = [...document.querySelectorAll('#app a.button')]
  ;(document.querySelector('#app a.main') ?? back).focus({ preventScroll: true })
  window.seisCostas = { back: () => { back.click(); return true } } // botón Atrás de la app (docs/android-tv.md)
  // Con el control de la TV, arriba y abajo avanzan media pantalla; a los costados se pasa de un botón a otro.
  addEventListener('keydown', e => {
    const d = { ArrowDown: 1, ArrowUp: -1 }[e.key], side = { ArrowRight: 1, ArrowLeft: -1 }[e.key]
    if (d) { e.preventDefault(); scrollBy({ top: d * innerHeight * .5, behavior: matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth' }) }
    if (side) { e.preventDefault(); stops[(stops.indexOf(document.activeElement) + side + stops.length) % stops.length].focus() }
    if (e.key === 'Escape') back.click()
  })
}
