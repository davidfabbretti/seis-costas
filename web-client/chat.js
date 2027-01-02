// Chat de la sala en el celular (docs/fase-1-contratos.md, sección 6).
// Vive fuera de #app, que se redibuja entero en cada cambio: así no se pierde lo que se está escribiendo ni se cierra el teclado.
import { h, toast } from './common.js'
import { badge } from './board.js'

const MAX = 120
/** [send] manda un texto y [changed] avisa que cambió la cantidad sin leer. */
export function createChat(send, changed) {
  const title = h('h2', { id: 'chat-title' }, 'Chat de la sala', h('button', { type: 'button', class: 'close', 'aria-label': 'Cerrar', onclick: () => close() }, '×'))
  const note = h('p', { class: 'note' }), list = h('ol', { class: 'talk', role: 'log', tabindex: 0, 'aria-label': 'Mensajes' })
  const text = h('input', { id: 'say', maxlength: MAX, autocomplete: 'off', enterkeyhint: 'send', placeholder: 'Escribí un mensaje', 'aria-label': 'Mensaje para toda la sala' })
  const form = h('form', { onsubmit: e => { e.preventDefault(); const t = text.value.trim(); if (t) { send(t); text.value = '' } text.focus() } }, text, h('button', { class: 'main' }, 'Enviar'))
  const box = document.body.appendChild(h('section', { class: 'chat', role: 'dialog', 'aria-modal': 'true', 'aria-labelledby': 'chat-title', hidden: true }, title, note, list, form))
  let known = null, seen = 0, lines = [], me

  // El teclado achica solo la parte visible: la ventana la sigue, para que el campo no quede tapado.
  const view = window.visualViewport
  const fit = () => { if (view && !box.hidden) { box.style.height = view.height + 'px'; box.style.top = view.offsetTop + 'px'; list.scrollTop = list.scrollHeight } }
  view?.addEventListener('resize', fit); view?.addEventListener('scroll', fit)
  box.addEventListener('keydown', e => { if (e.key === 'Escape') close() })

  const last = () => lines.at(-1)?.n ?? 0
  const unread = () => lines.filter(x => x.n > seen && x.from !== me).length
  function close() { if (!box.hidden) { box.hidden = true; text.blur(); changed() } }
  return {
    unread, close,
    open() { box.hidden = false; seen = last(); document.getElementById('toast').classList.remove('on'); fit(); list.scrollTop = list.scrollHeight; text.focus(); changed() },
    /** Al cambiar de sala: lo que ya estaba escrito al entrar no cuenta como nuevo. */
    reset() { close(); known = null; seen = 0; lines = []; list.replaceChildren(); text.value = '' },
    update(next, players, self, status) {
      me = self; note.textContent = status
      const before = lines; lines = next
      if (known == null) known = seen = last()
      if (last() < known) known = seen = 0 // el servidor se reinició: el chat empieza de nuevo
      const fresh = lines.filter(x => x.n > known && x.from !== me)
      known = last()
      if (!box.hidden) seen = known
      else if (fresh.length) toast(`${players[fresh.at(-1).from].name}: ${fresh.at(-1).text}`)
      if (before.length === lines.length && before.at(-1)?.n === lines.at(-1)?.n && list.childElementCount) return
      const atEnd = list.scrollHeight - list.scrollTop - list.clientHeight < 60
      list.replaceChildren(...lines.length ? lines.map(x => h('li', { class: x.from === me ? 'mine' : '' }, badge(x.from), h('div', {}, h('b', {}, x.from === me ? 'Vos' : players[x.from].name), h('span', {}, x.text)))) : [h('li', { class: 'none' }, 'Todavía no hay mensajes. Los ve toda la sala, también en la TV.')])
      if (atEnd) list.scrollTop = list.scrollHeight
    },
  }
}
