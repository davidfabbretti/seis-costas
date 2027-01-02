// Instrucciones del juego: las comparten la página /instrucciones y la ayuda del celular. Fuente: docs/reglas-motor.md.
import { RES, KINDS, CARDS, COSTS, h } from './common.js'
import { resIcon, pieceIcon, costIcons, awardIcon } from './board.js'

const p = (...x) => h('p', {}, ...x), b = x => h('b', {}, x)
const list = (...items) => h('ul', {}, items.map(x => h('li', {}, x)))
const item = (icon, title, ...text) => h('div', { class: 'ritem' }, icon, h('div', {}, b(title), p(...text)))
const HOW = {
  WALKWAY: 'Va en un borde libre y tiene que tocar algo tuyo. No puede pasar a través de una construcción ajena.',
  SHELTER: 'Va en una esquina libre a la que llegue una pasarela tuya, sin otra construcción en las esquinas vecinas.',
  LIGHTHOUSE: 'Reemplaza un refugio tuyo y junta el doble de recursos.',
  CARD: 'Se roba del mazo y solo la ves vos.',
}
const CARD_COUNT = { LOOKOUT: 14, LOW_TIDE: 2, SALVAGE: 2, SEA_TOLL: 2, LEGEND: 5 }

const SECTIONS = [
  ['El objetivo', () => [p('Sos una de las cuatro familias de fareros de un archipiélago cubierto por la bruma. ', b('Gana quien llega a 10 puntos en su propio turno.'))]],
  ['Para empezar', () => [list(
    'En la TV, elegí “Crear sala”. Cada persona escanea el código con su celular y escribe su nombre.',
    'Los lugares libres se completan con bots desde la TV. Tiene que jugar al menos una persona con su celular.',
    'La TV muestra el tablero para todos. Tu celular es tu mando y tu mano secreta.',
    'Con “Chat” le escribís a toda la sala. Los últimos mensajes también se ven en la TV.')]],
  ['Los recursos', () => [h('div', { class: 'rres' }, KINDS.map(k => h('span', { class: 'chip', vars: { '--c': RES[k].c } }, resIcon(k), RES[k].name))),
    p('Cada islote da un recurso y tiene un número. Cuando los dados suman ese número, cobran ', b('todos'), ' los que tengan algo en sus esquinas: ', b('1 recurso por refugio y 2 por faro.'), ' El Bajío no da nada.'),
    p('El 6 y el 8 son los números que más salen; el 2 y el 12, los que menos. Si en el banco no alcanza un recurso para todos, nadie lo cobra; si le tocaba a una sola familia, recibe lo que quede.')]],
  ['La primera ronda', () => [p('Por turnos, cada familia funda un refugio con una pasarela al lado. Después se repite en orden inverso. El segundo refugio te da un recurso por cada islote que toca.')]],
  ['Tu turno', () => [h('ol', {}, h('li', {}, b('Tirá los dados.'), ' Se reparten los recursos.'), h('li', {}, b('Intercambiá'), ' con las otras familias o con el banco.'), h('li', {}, b('Construí'), ' o comprá cartas. Desde acá ya no se vuelve a intercambiar.')),
    p('En cualquier momento de tu turno podés jugar una carta, incluso antes de tirar.')]],
  ['Qué se puede construir', () => [COSTS.map(c => h('div', { class: 'ritem' }, pieceIcon(c.piece, 0), h('div', {}, b(c.name), ' ', h('small', {}, c.gives), costIcons(c.cost), p(HOW[c.piece])))),
    p('Cada familia tiene 15 pasarelas, 5 refugios y 4 faros.')]],
  ['Si sale 7: la Bruma', () => [item(awardIcon('MIST'), 'Nadie cobra', 'Quien tenga más de 7 recursos descarta la mitad, redondeando para abajo.'),
    p('Después, quien tiró mueve la Bruma a otro islote y puede robarle un recurso al azar a alguien que esté en sus esquinas. ', b('Mientras la Bruma está sobre un islote, ese islote no produce.'))]],
  ['Intercambios', () => [list(
    'Siempre participa quien tiene el turno. Los demás también le pueden hacer ofertas, pero no comercian entre sí.',
    'Cada lado tiene que dar algo, y no puede ser el mismo recurso.',
    'Con el banco: 4 iguales por 1 a elección.',
    'Con un refugio o faro en un puerto: 3 por 1, o 2 por 1 del recurso que indica el puerto.')]],
  ['Las cartas', () => [Object.entries(CARDS).map(([k, [name, text]]) => h('div', { class: 'ritem' }, h('span', { class: 'count' }, `×${CARD_COUNT[k]}`), h('div', {}, b(name), p(text)))),
    p('Se juega una por turno y nunca en el mismo turno en que la compraste. Las Leyendas no se juegan: suman en secreto.')]],
  ['Los dos logros', () => [item(awardIcon('GREAT_CROSSING'), 'Gran travesía · 2 puntos', 'Para quien primero una 5 pasarelas seguidas, sin contar ramas. Te la quita quien haga una más larga, y se puede cortar construyendo en el medio.'),
    item(awardIcon('COAST_GUARD'), 'Guardia costera · 2 puntos', 'Para quien primero juegue 3 Vigías. Te la quita quien juegue más que vos.')]],
  ['Los puntos', () => [list('Refugio: 1 punto.', 'Faro: 2 puntos.', 'Leyenda: 1 punto.', 'Gran travesía y Guardia costera: 2 puntos cada una.')]],
  ['Pausas y cortes', () => [list(
    'En la TV, el botón de las tres rayas, arriba a la derecha, abre las opciones: ahí se pausa. La partida se guarda sola y se retoma con “Reanudar”.',
    'Si se corta tu conexión, al minuto un bot juega por vos. Cuando volvés, recuperás tu lugar.',
    'Si no queda ningún celular conectado, los bots esperan y la partida sigue cuando alguien vuelve.',
    'Para dejarla sin terminar: pausá en la TV y elegí “Terminar partida”. Queda sin ganador y no se puede reanudar.',
    'Al terminar, “Otra partida” en la TV arranca de nuevo con la misma mesa, sin volver a escanear.')]],
]
export const rules = () => h('div', { class: 'rules' }, SECTIONS.map(([title, body]) => h('section', {}, h('h3', {}, title), body())))
