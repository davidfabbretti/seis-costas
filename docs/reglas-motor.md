# Especificación de reglas del motor

Resumen propio de las mecánicas del juego básico (fuente: `Catan-Plus-reglas.pdf`, págs. 2-6).
Cada regla tiene un ID para citarlo en código y tests. Alcance: 4 jugadores, 19 hexágonos.
Se usan términos genéricos; los nombres visibles en el juego están en `identidad.md`.

## Componentes
- **C1** Terrenos: 4 madera, 4 lana, 4 cereal, 3 arcilla, 3 mineral, 1 desierto (no produce).
- **C2** 18 fichas numeradas: una de 2 y una de 12; dos de cada una de 3, 4, 5, 6, 8, 9, 10 y 11. El desierto no lleva ficha.
- **C3** 9 puertos: 4 genéricos (3:1) y 5 especiales (2:1, uno por recurso).
- **C4** Banco: 19 cartas de cada recurso.
- **C5** 25 cartas de desarrollo: 14 caballeros, 6 de progreso, 5 de punto de victoria.
- **C6** Piezas por jugador: 5 poblados, 4 ciudades, 15 carreteras. Sin piezas en reserva no se construye.

## Preparación
- **P1** Cada jugador empieza con 2 poblados y 2 carreteras.
- **P2** Uno de los poblados iniciales otorga 1 recurso por cada terreno productivo adyacente.

## Turno
- **T1** Orden: producción → comercio → construcción → fin de turno.
- **T2** Se puede jugar una carta de desarrollo en cualquier momento del turno propio, incluso antes de tirar los dados.

## Producción
- **R1** Se suman dos dados; producen los terrenos con ese número, para todos los jugadores.
- **R2** Cada poblado adyacente recibe 1 recurso y cada ciudad 2.
- **R3** El terreno ocupado por el ladrón no produce.

## Siete y ladrón
- **L1** Con un 7 nadie recibe recursos.
- **L2** Quien tenga más de 7 recursos elige y descarta la mitad, redondeando hacia abajo (9 → 4).
- **L3** Tras los descartes, el jugador activo mueve el ladrón a un hexágono distinto del actual.
- **L4** Puede robar 1 recurso al azar a un jugador con poblado o ciudad adyacente; si hay varios, elige a quién.
- **L5** Después, el turno sigue en la fase de comercio.

## Comercio
- **M1** Todo intercambio entre jugadores incluye al jugador activo; los demás no comercian entre sí. Los otros también pueden hacerle ofertas.
- **M2** Banco: 4 iguales por 1 a elección.
- **M3** Con poblado o ciudad en puerto: 3:1 genérico, o 2:1 del recurso indicado.

## Construcción
| ID | Elemento | Costo | PV |
|---|---|---|---|
| **B1** | Carretera | 1 arcilla, 1 madera | 0 |
| **B2** | Poblado | 1 arcilla, 1 madera, 1 lana, 1 cereal | 1 |
| **B3** | Ciudad | 3 mineral, 2 cereal | 2 |
| **B4** | Carta de desarrollo | 1 mineral, 1 lana, 1 cereal | según carta |

- **B5** Máximo una carretera por arista. Debe conectar con una carretera, poblado o ciudad propios, sin atravesar un vértice con construcción ajena.
- **B6** Un poblado requiere vértice libre, carretera propia que llegue a él y los vértices vecinos sin construcciones de nadie.
- **B7** Una ciudad solo reemplaza un poblado propio, que vuelve a la reserva.
- **B8** Lo pagado vuelve al banco.

## Cartas de desarrollo
- **D1** Se compra la carta superior del mazo y queda oculta para los demás.
- **D2** No se juega en el turno en que se compró.
- **D3** Caballero: aplica L3 y L4, sin descartes. Queda a la vista.
- **D4** Progreso: aplica su efecto y sale del juego.
- **D5** Los puntos de victoria se mantienen ocultos y se revelan solo al alcanzar 10 PV gracias a ellos.

## Bonificaciones y final
- **V1** Ruta más larga (2 PV): primera ruta continua de 5 o más carreteras, sin sumar bifurcaciones. Una construcción ajena la corta. Pasa a quien la supere.
- **V2** Mayor ejército (2 PV): primero con 3 caballeros jugados. Pasa de inmediato a quien juegue más que su dueño; empatar no alcanza.
- **V3** Gana quien tiene 10 o más PV en su propio turno, ya sea al comenzarlo o durante él.

## Reglas de la casa: el PDF no las define
El PDF remite a un manual aparte que no está en `docs/`. Estas reglas fueron **confirmadas por el usuario el 2026-12-29** y son obligatorias como el resto.

- **X1** Colocación inicial: ida y vuelta (1-2-3-4-4-3-2-1); los recursos iniciales salen del segundo poblado.
- **X2** Tablero aleatorio: 6 y 8 nunca adyacentes; el ladrón empieza en el desierto.
- **X3** Progreso, 2 de cada una: construir 2 carreteras gratis; tomar 2 recursos del banco; reclamar a todos un recurso elegido.
- **X4** Banco insuficiente: si no alcanza para todos, nadie recibe ese recurso; si afecta a un solo jugador, recibe lo que quede.
- **X5** Máximo una carta de desarrollo jugada por turno (los puntos de victoria no cuentan).
- **X6** Si se corta la ruta más larga: la conserva su dueño si empata en el máximo; si no, pasa al único líder con 5 o más; si hay empate, queda sin dueño.
- **X7** Primer jugador: sorteo, en lugar del criterio de edad del reglamento.
- **X8** Toda oferta entre jugadores incluye al menos un recurso de cada lado; no se regalan recursos.
- **X9** Puertos en posiciones fijas propias de este juego (ver `fase-1-contratos.md`), con los tipos sorteados en cada partida.
- **X10** Un mismo recurso no puede estar en ambos lados de una oferta entre jugadores.
- **X11** La carta de 2 carreteras gratis se puede jugar si es posible colocar al menos una; la que no se pueda colocar se pierde.
- **X12** (anulada por el usuario el 2027-01-02) Entre el 2026-12-29 y esa fecha el mayor ejército quedaba fijo para el primero en jugar 3 caballeros. Ahora rige V2, como en el reglamento: se lo lleva quien juegue más que su dueño.
- **X13** (confirmada el 2026-12-29) La TV puede terminar una partida antes de que alguien gane: queda sin ganador y no se puede reanudar.
- **X14** (pedida el 2026-12-29) No se juega solo entre bots: tiene que haber al menos un celular conectado y jugando. Sin él, la partida no empieza, y si ya empezó, los bots esperan hasta que vuelva alguno. No se puede ceder a un bot el último asiento jugado desde un celular.

## Fuera de alcance
Ampliación de 5-6 jugadores, miniexpansiones y escenarios (págs. 7-12).
