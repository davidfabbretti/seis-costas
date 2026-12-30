import { h, mount, credit } from './common.js'
import { rules } from './rules.js'

const back = h('a', { class: 'button', href: '/', onclick: e => { if (history.length > 1) { e.preventDefault(); history.back() } } }, 'Volver')
mount(document.getElementById('app'), h('header', {}, h('h1', {}, 'Cómo se juega'), back), rules(), credit())
back.focus({ preventScroll: true })
window.seisCostas = { back: () => { back.click(); return true } } // botón Atrás de la app (docs/android-tv.md)
// Con el control de la TV, cada flecha avanza media pantalla.
addEventListener('keydown', e => {
  const d = { ArrowDown: 1, ArrowUp: -1 }[e.key]
  if (d) { e.preventDefault(); scrollBy({ top: d * innerHeight * .5, behavior: matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth' }) }
  if (e.key === 'Escape') back.click()
})
