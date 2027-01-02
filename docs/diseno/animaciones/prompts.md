# Animaciones hiperrealistas de la TV: eventos, keyframes y prompts

Clips de **3 segundos** (4 como mucho) que la TV muestra cuando pasa algo importante. Cada uno va de una imagen inicial a una final con la cámara fija.

## 1. Eventos

| Prioridad | Evento | Archivo | Imagen inicial | Imagen final | Clips |
|---|---|---|---|---|---|
| 1 | Construye una **pasarela** | `pasarela` | Dos islotes separados | Una pasarela los une | 4 |
| 1 | Construye un **refugio** | `refugio` | Islote vacío | Cúpula con las ventanas encendidas | 4 |
| 1 | Construye un **faro** | `faro` | Refugio | Faro encendido en el mismo lugar | 4 |
| 1 | Gana la **Gran travesía** | `travesia` | Seis islotes unidos, a oscuras | Se encienden los faroles de todo el recorrido | 4 |
| 1 | Gana la **Guardia costera** | `guardia` | Tres puestos apagados | Tres haces de luz | 4 |
| 1 | **Gana la partida** | `victoria` | Archipiélago con el faro apagado | Faro encendido y fuegos artificiales | 4 |
| 2 | Juega un **Vigía** | `vigia` | La bruma cubre el puesto | El farol la aparta | 4 |
| 2 | Sale un **7** | `bruma` | Islote despejado | La Bruma lo cubre | 1, sin jugador |
| 3 | Juega **Marea baja** | `marea` | Mar entre islotes | Fondo a la vista y dos pasarelas | 4 |
| 3 | Juega **Naufragio** | `naufragio` | Dos cajones a la deriva | Cajones en la playa | 4 |
| 3 | Juega **Tributo del mar** | `tributo` | Balsas lejanas | Balsas cargadas junto al muelle | 4 |

Total: 41 clips. La prioridad 1 son 24. Quedan afuera, por frecuentes o privados: tirada común, comercio, compra de cartas y Leyenda (es secreta hasta el final).

## 2. Jugadores

| Archivo | `{COLOR}` | `{EMBLEM}` |
|---|---|---|
| `ambar` | amber yellow (#FFB62E) | triangle |
| `magenta` | vivid cool magenta pink with a purple tint, not red (#F0419B) | square |
| `turquesa` | bright turquoise (#35D6E6) | diamond |
| `hueso` | bone white (#FFF6E0) | plus sign |

## 3. Guías
`guias/<evento>-<jugador>-<inicio|fin>.png`: 82 dibujos de composición. No se animan directamente. Se regeneran con `python3 tools/animaciones.py [evento ...]`.

## 4. Fotos (Gemini, «Crear imagen»)
Una conversación por evento, en este orden. Así se probó con el faro.

1. **Foto final, ámbar.** Adjuntar `<evento>-ambar-fin.png` y usar el prompt A con la escena del evento.
2. **Foto inicial, ámbar.** Editar la anterior con el prompt B.
3. **Otros colores.** Editar las fotos ámbar con el prompt C, dos por jugador. En `pasarela`, `refugio` y `marea` la foto inicial no tiene color: sirve la misma para los cuatro.

Guardarlas como `fotos/<evento>-<jugador>-<inicio|fin>.png`.

### Prompt A: foto final
```text
Use the attached flat illustration strictly as a layout guide and turn it into a hyperrealistic cinematic photograph, 16:9. Keep the same camera, horizon, moon and the same position and size of every element. Scene: {SCENE} The setting is a calm dark petrol-blue ocean at night under a full moon and stars, with low rocky islets covered in moss and coastal grass. Every emblem is one plain solid dark {EMBLEM} with nothing inside it. Wet rock, foam at the shoreline, weathered paint, rust, natural colour grading, 35mm lens, fine film grain. No text, no people, no other buildings.
```

### Prompt B: foto inicial
```text
Edit this exact photograph. Keep the camera, framing, islets, rocks, plants, moon, stars and water identical and in the same place. Change only this: {CHANGE} Hyperrealistic, no text.
```

### Prompt C: otro jugador
```text
Edit this exact photograph. Keep the camera, framing, shapes, lights, islets, rocks, plants, moon, stars and water identical and in the same place. Change only the paint: everything painted amber yellow becomes {COLOR}, and every dark triangle becomes one plain solid dark {EMBLEM} of similar size. Hyperrealistic, no text.
```
Si la conversación ya tiene varias fotos, empezar con «Go back to the photograph with ...» para indicar cuál.

## 5. Video (Gemini, «Crear vídeo»)
Adjuntar la foto inicial y la final, en ese orden. 16:9. La app de Gemini no tiene ajuste de duración y hasta ahora entregó siempre 10 segundos: se insiste al principio del prompt, se pide que la acción termine en los primeros 3 y, si hace falta, se recorta. El sonido se conserva (pedido del usuario del 2026-12-31, después de escuchar los primeros): se recorta junto con la imagen, se empareja el volumen con `loudnorm=I=-20:TP=-2` y se apaga en el último medio segundo. Los textos son cortos a propósito: con el video de bienvenida Gemini rechazó uno largo.

```text
Create a video that is exactly 4 seconds long. Duration: 4 seconds, not longer. Natural sound effects of the scene, no music, no voices.
Smooth transition from the first image to the second image. Realistic night seascape, locked-off camera, one continuous shot. {ACTION} The whole transformation is fast and is completely finished within the first 3 seconds; after that the final image holds still. Gentle waves. No text, no people, no camera movement, no cuts.
```

## 6. Textos por evento
En `{SCENE}` y `{ACTION}`, `{COLOR}` es el del jugador.

### `pasarela`
- `{SCENE}`: `a sturdy wooden plank footbridge with rope railings, its planks painted {COLOR}, joins two rocky islets, one at each side of the frame.`
- `{CHANGE}`: `remove the footbridge and its posts completely, leaving open water between the two islets.`
- `{ACTION}`: `{COLOR} wooden planks fly in and lock into place one after another from left to right, the railings snap onto the finished footbridge and its four {COLOR} lanterns light up.`
- No se usaron la escena ni las guías: la foto final es la pasarela del frente de `travesia-<jugador>-fin` (recorte 760×428 desde 926,950, llevado a 1280×720), con barandas de madera y faroles. Se generó solo la inicial, sin pasarela, que sirve para los cuatro.

### `refugio`
- `{SCENE}`: `a small low dome-shaped shelter of weathered plaster painted {COLOR}, with three small glowing windows and the emblem above them, stands on a rocky islet.`
- `{CHANGE}`: `remove the shelter completely, restoring natural rock and grass.`
- `{ACTION}`: `Stone and plaster rise from the ground and close into a {COLOR} dome, a little dust blows away and the three windows light up.`
- No se usaron la escena ni las guías: la foto final es `faro-<jugador>-inicio`, que ya muestra el refugio. Se generó solo la inicial, con el islote vacío, que sirve para los cuatro.

### `faro`
- `{SCENE}`: `a weathered masonry lighthouse painted {COLOR}, with an iron railing and a lit glass lantern, the emblem on the tower and two soft volumetric light beams, stands on a rocky islet.`
- `{CHANGE}`: `remove the lighthouse and its beams, and in its place put a small low dome-shaped shelter of weathered plaster painted the same colour, about one third of the lighthouse height, with three small glowing windows and the same emblem above them.`
- `{ACTION}`: `The {COLOR} shelter grows upwards into a tall lighthouse, course by course of masonry; then the lantern flares on and its beams sweep out over the sea.`

### `travesia`
- `{SCENE}`: `six rocky islets form a winding chain that recedes into the distance, joined by five wooden footbridges with planks painted {COLOR}; warm lanterns glow on the posts along every bridge and reflect on the water.`
- `{CHANGE}`: `turn off every lantern on the bridges, leaving them unlit under the moonlight.`
- `{ACTION}`: `Lanterns light up one after another along the {COLOR} footbridges, a wave of warm light running from the nearest islet to the farthest.`

### `guardia`
- `{SCENE}`: `three tall wooden watch posts with cabins and roofs painted {COLOR} and the emblem on each cabin, the middle one larger, stand on one rocky islet; each has a lit lantern that sends out volumetric light beams.`
- `{CHANGE}`: `turn off the three lanterns and remove all the light beams.`
- `{ACTION}`: `The lanterns of the three {COLOR} watch posts ignite, left, right and centre, and their beams sweep the sea and cross in the sky.`

### `victoria`
- `{SCENE}`: `a tall {COLOR} lighthouse with a lit lantern and light beams stands on the central islet, between two small domes painted {COLOR}, with {COLOR} footbridges to an islet with a matching dome at each side; three large {COLOR} fireworks burst in the sky and reflect on the water.`
- `{CHANGE}`: `remove the fireworks and their reflections, turn off the lighthouse lantern and remove its beams.`
- `{ACTION}`: `The lighthouse lantern flares on, its beams sweep the sea and three {COLOR} fireworks burst above it, reflected on the water.`

### `vigia`
- `{SCENE}`: `a tall wooden watch post with its cabin and roof painted {COLOR}, the emblem on the cabin and a lit lantern with light beams, stands on a rocky islet; two low banks of sea fog remain at the left and right edges.`
- `{CHANGE}`: `turn off the lantern, remove the beams and cover the islet and the water with a thick low bank of sea fog with large slow spiral swirls, leaving only the top of the watch post visible.`
- `{ACTION}`: `The lantern of the {COLOR} watch post ignites and its light pushes the thick swirling fog away towards both edges, uncovering the islet.`

### `marea`
- `{SCENE}`: `the tide is very low: wet sand, coral and kelp are exposed between three rocky islets, and two wooden footbridges with planks painted {COLOR} join them.`
- `{CHANGE}`: `remove the two footbridges and raise the sea so that open water covers all the sand, coral and kelp between the islets.`
- `{ACTION}`: `The sea draws back quickly, exposing wet sand, coral and kelp, and two {COLOR} footbridges unroll between the islets.`

### `naufragio`
- `{SCENE}`: `two weathered wooden crates with a band painted {COLOR} and the emblem lie on a wet sandy beach in the foreground, one filled with cattail reeds and the other with white salt crystals; dark sea behind.`
- `{CHANGE}`: `remove the two crates from the beach and show two small closed crates with the same painted band floating far away in the sea.`
- `{ACTION}`: `A wave carries the two floating crates to the shore, leaves them on the wet sand and draws back; their lids fall open.`

### `tributo`
- `{SCENE}`: `seen from a wooden pier with planks and corner posts painted {COLOR} at the bottom of the frame, three small unmanned wooden rafts float right next to it, loaded with kelp, white salt crystals and blue-grey stone slabs.`
- `{CHANGE}`: `move the three rafts far away towards the horizon, small in the distance.`
- `{ACTION}`: `The current brings the three loaded rafts quickly from the horizon to the {COLOR} pier, where they bump softly and stop.`

### `bruma` (sin jugador)
Es al revés: primero se hace la foto **inicial** con `bruma-inicio.png` y el prompt A sin la frase del emblema; la final se saca con el prompt B.
- `{SCENE}`: `a rocky islet covered in tall cattail reeds in clear moonlight; a small bank of sea fog approaches from the right edge.`
- `{CHANGE}`: `cover the islet and the water with a dense, opaque, thick white bank of sea fog that completely hides the islet, the rocks and the water, like a sea of clouds, with only the very tips of a few cattails showing and one very large, clearly visible spiral swirl in the centre; the sky stays clear.`
- `{ACTION}`: `Dense sea fog rushes in from the right, swallows the islet and coils into one large spiral.`

## 7. Qué revisar
- Entre la foto inicial y la final, la luna, el horizonte y las rocas no se mueven.
- El color se distingue a tres metros, sobre todo hueso y ámbar con luz cálida.
- El emblema es una figura lisa. El modelo tiende a dibujarle otra adentro al triángulo, y queda igual al de una marca ajena.
- No hay texto, personas ni objetos agregados.

## 8. Estado
Las fotos (`fotos/`) y los videos originales (`clips/`) no se suben al repositorio: están solo en la PC de David.
- 2026-12-31: guías dibujadas. En Gemini se probó `faro`: ámbar final, ámbar inicial y magenta final. El encuadre se mantiene en las tres. El magenta salió rojizo; se reforzó el color en la tabla y falta volver a probarlo. Fotos ámbar en `fotos/`.
- 2026-12-31: clip de prueba de `faro` ámbar, con las dos fotos y el prompt de la sección 5. Gemini aceptó imagen inicial y final, pero devolvió **10 segundos a 1280×720** aunque se pidieron 3. La transformación termina antes del segundo 3 y la cámara no se mueve: se usan los primeros 3,5 segundos. Después hay un cambio raro en el haz (segundo 8), que queda afuera.
- 2026-12-31: fotos de `faro` en los cuatro colores (el magenta se aprobó como salió). Clips hechos: ámbar y magenta. **Faltan turquesa y hueso**: las fotos ya están en `fotos/`; Gemini cortó por cuota de video.
- En la TV: `web-client/faro-ambar.mp4` son los primeros 3,5 s. `web-client/faro-magenta.mp4` salió más lento: va del segundo 1 al 6,9 al doble de velocidad, más medio segundo quieto. Originales en `clips/`. Hay que mirar cada clip antes de recortarlo.
- Para sumar uno: el archivo en `web-client/`, su nombre en `CLIPS` (`fx.js`) y en `ASSETS` (`Main.kt`), y en la lista de `ServerTest`. El jugador sin clip conserva la animación de siempre.
- Se usa MP4 y no GIF: el mismo clip pesa 0,7 MB contra 21,9 MB, y el GIF deja granulado el cielo.
- 2026-12-31: clips turquesa y hueso hechos e integrados, con el prompt nuevo de la sección 5: van del segundo 0,6 al 4,1, sin acelerar. **El faro está completo en los cuatro colores.** Visto en el navegador de la PC; falta en una TV real.
- 2026-12-31: **victoria completa en los cuatro colores**, fotos y videos. En la TV va primero el video, después el cartel con papelitos y al final el panel. Recortes de 3,7 s, sin acelerar, desde el segundo 0,4 (ámbar), 0,6 (magenta), 0 (turquesa) y 0,4 (hueso).
- Duración: aun pidiendo «exactamente 4 segundos» al principio, Gemini entregó 10. Se recorta siempre.
- Cuota de Gemini Plus: varía. Dos tandas se cortaron después de dos videos y la de la victoria dejó hacer los cuatro seguidos. Las fotos no la gastaron.
- 2026-12-31: fotos de `travesia` y `guardia` completas (ocho y ocho). Faltan sus ocho videos; la cuota vuelve ese día a las 17:15. En `travesia`, la luz de los faroles y sus reflejos también toman el color del jugador, porque las pasarelas se ven chicas: al pedir el video, nombrar los faroles con ese color.
- 2026-12-31: mientras faltan los videos de `travesia` y `guardia`, la TV muestra un clip mudo de 3,6 s que funde la foto inicial con la final. Al tener el video definitivo se reemplaza `web-client/<evento>-<jugador>.mp4`, sin tocar código.
- 2026-12-31: la victoria pasa a durar 10 s (pedido del usuario): va el original entero, con sus dos tandas de fuegos.
- 2026-12-31: `pasarela` en la TV, a pantalla completa como los demás (decisión del usuario); si enseguida pasa otra cosa con video, le cede el lugar. Por ahora es un fundido mudo de 3 s con la pasarela del frente recortada de las fotos de `travesia` (recorte 760×428 desde 926,950). Faltan sus fotos propias y sus videos.
- Corrección sobre la cuota: las fotos **sí** la gastan. Es una sola bolsa por franja horaria para fotos y videos, más un límite semanal; se ve en gemini.google.com/usage.
- 2026-12-31: **`travesia` completa en los cuatro colores, con video y sonido.** Recortes de 3,6 s, sin acelerar, desde el segundo 0 (ámbar), 0,2 (magenta y turquesa) y 0,6 (hueso). Faltan los videos de `guardia` y `pasarela`, que siguen con el fundido de fotos.
- Cuota medida: cada video gasta cerca del 24 % de la franja horaria, así que entran cuatro por franja (un evento completo). Se pueden pedir a la vez, en pestañas distintas.
- 2027-01-01: **`guardia` completa en los cuatro colores, con video y sonido.** Recortes sin acelerar: 3,6 s desde el segundo 0,2 (ámbar y magenta), 4 s desde el 0,3 (turquesa, que termina más tarde) y 3,5 s desde el 0 (hueso, porque después se le apaga un farol). Solo `pasarela` sigue con el fundido de fotos.
- 2027-01-01: **`pasarela` completa en los cuatro colores, con video y sonido.** Recortes sin acelerar desde el segundo 0: 3,8 s (ámbar, magenta y hueso) y 4 s (turquesa, por el destello de los faroles). En el ámbar original vuelven a volar tablones en el segundo 6, que queda afuera. Una sola foto nueva, que gastó el 1 % de la franja.
- 2027-01-01: `refugio` integrado en la TV, también al fundar, con un fundido mudo de 3 s entre sus fotos hasta tener los videos. Prioridad si se pisan: la pasarela cede ante cualquiera y el refugio, ante el faro, los logros y la victoria.
- 2027-01-02: **`refugio` completo en los cuatro colores, con video y sonido.** Recortes de 3,8 s sin acelerar, desde el segundo 0. Con esto están los seis eventos importantes; quedan, opcionales, `vigia`, `bruma`, `marea`, `naufragio` y `tributo`.
- 2027-01-02: **`bruma` completa, con video y sonido** (3,8 s desde el segundo 0). Sale con cada 7, después de los dados. La primera foto final tenía poca niebla y no tapaba el islote: se reforzó el texto de la sección 6.
- 2027-01-02: `vigia` con sus ocho fotos y los videos de ámbar, magenta y turquesa (3,8 s desde el segundo 0). **Falta el video de hueso**: por ahora es un fundido mudo de 3 s entre sus fotos; al tenerlo se reemplaza `web-client/vigia-hueso.mp4`, sin tocar código.
- Con video no se repite el cartel de la carta ni el del 7. Prioridad si se pisan, de menor a mayor: Bruma, pasarela, refugio, Vigía y, por encima, faro, logros y victoria.
- Once fotos y cuatro videos entraron en una sola franja de cuota.
