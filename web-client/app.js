// Descarga e instalación de la app de Android TV (docs/android-tv.md). Los menús de cada TV se verificaron el 2027-01-02.
import { h } from './common.js'
import { guide } from './guide.js'

const p = (...x) => h('p', {}, ...x), b = x => h('b', {}, x), li = (...x) => h('li', {}, ...x)
const ul = (...x) => h('ul', {}, x), ol = (...x) => h('ol', {}, x)
const section = (title, ...x) => h('section', {}, h('h3', {}, title), x)

guide('App para Android TV',
  h('div', { class: 'download' },
    h('a', { class: 'button main', id: 'apk', href: '/assets/seis-costas-tv.apk', download: 'seis-costas-tv.apk' }, 'Descargar la app'),
    p('Abre Seis Costas a pantalla completa, con su ícono entre las apps de la TV. Es gratis, pesa poco más de 1 MB y no está en Google Play: se instala a mano, una sola vez.')),
  h('div', { class: 'rules' },
    section('¿Sirve para tu TV?', ul(
      li(b('Sí: '), 'Android TV y Google TV, desde Android 6, y los Fire TV con Fire OS.'),
      li(b('No: '), 'Samsung, LG, Roku, Apple TV y los Fire TV nuevos con Vega OS. Ahí se juega igual desde el navegador de la TV.')),
      p('Para saber qué tiene un Fire TV: Configuración → Mi Fire TV → Acerca de. Si la versión empieza con “1.”, es Vega OS.')),
    section('Desde este navegador, en la TV', ol(
      li('Elegí ', b('“Descargar la app”'), ' y, si el navegador pregunta, confirmá.'),
      li('Abrí el archivo ', b('seis-costas-tv.apk'), ' desde el aviso o desde las descargas del navegador.'),
      li('La primera vez, la TV avisa que no permite instalar desde ahí. Entrá en ', b('Configuración'), ', habilitá ese navegador y volvé.'),
      li('Elegí ', b('Instalar'), ' y después ', b('Abrir'), '.'))),
    section('Si no funciona: con Downloader', ol(
      li('En la tienda de apps de la TV, buscá e instalá ', b('Downloader'), ', que es gratis.'),
      li('Dale permiso para instalar apps (ver “Dónde está el permiso”).'),
      li('Abrila, escribí esta dirección y elegí Go:', h('code', {}, location.origin + '/app')),
      li('Elegí ', b('“Descargar la app”'), ' y, cuando termine, ', b('Instalar'), '.'))),
    section('Dónde está el permiso', p('Se da a cada app por separado: habilitá solo el navegador o Downloader, el que uses. Los nombres cambian un poco según la marca.'), ul(
      li(b('Google TV y Android TV: '), 'Configuración → Aplicaciones → Seguridad y restricciones → Fuentes desconocidas.'),
      li(b('Si no está ahí: '), 'Configuración → Privacidad → Seguridad → Instalar apps desconocidas.'),
      li(b('Fire TV: '), 'Configuración → Mi Fire TV → Opciones para desarrolladores → Instalar apps desconocidas.')),
      p('Cuando termines, podés volver a quitarlo: la app sigue funcionando.')),
    section('La primera vez que la abrís', ol(
      li('Pide la dirección del servidor. Tiene que decir:', h('code', {}, location.origin)),
      li('Elegí ', b('Entrar'), ' y escribí el código de emparejamiento, el mismo que usás en el navegador.')),
      p('Queda guardado. Después se actualiza sola junto con el juego.')),
    section('Si algo no sale', ul(
      li(b('No aparece el ícono: '), 'buscalo en la lista completa de apps de la TV.'),
      li(b('“No se instaló la app”: '), 'revisá que haya espacio libre. Si ya tenías otra versión, desinstalala y probá de nuevo.'),
      li(b('La TV dice que no conoce la app: '), 'es porque no está en Google Play. Seguí solo si la descargaste de esta página.'),
      li(b('No se conecta: '), 'si la dirección empieza con http://192.168, la TV tiene que estar en la misma red que el servidor.')))))
