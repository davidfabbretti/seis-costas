# Video de bienvenida hiperrealista: keyframes y prompts

Tres clips que forman un ciclo. Cada uno termina en la imagen con la que empieza el siguiente, y el último vuelve al principio.

| Clip | Imagen inicial | Imagen final | Qué pasa |
|---|---|---|---|
| A | `real-1` | `real-2` | La bruma se abre y aparecen las islas |
| B | `real-2` | `real-3` | Se encienden los faros y se tienden las pasarelas |
| C | `real-3` | `real-1` | Se apagan las luces y vuelve la bruma |

Los dibujos `1-bruma.png`, `2-despeja.png` y `3-luces.png` son la guía de composición; no se animan directamente. Se regeneran con `python3 tools/bienvenida.py`.

El título va por encima en la página: **ni las imágenes ni el video llevan texto**.

## 1. Fotos realistas con Nano Banana
Todo en **una sola conversación** y en este orden. Se hace primero la escena completa y las otras dos se sacan **editando esa foto**, no los dibujos: así las islas quedan en el mismo lugar en las tres.

### Foto `real-3` (adjuntar `3-luces.png`)
```text
Use the attached flat illustration strictly as a layout guide and turn it into a hyperrealistic cinematic photograph. Keep the same camera, horizon line and the same position and relative size of every island, lighthouse, dome, bridge and the moon.

Scene: a small archipelago at night on a dark, calm, petrol-blue ocean, seen from a low aerial drone viewpoint, full moon with its reflection on the water, real starry sky. Five rocky islets, each with its own natural material and dominant colour:
- front centre: lush green marsh islet with tall cattail reeds;
- left: islet of red-orange coral rock with large branching corals exposed at low tide;
- right: teal-green islet covered in wet, glossy kelp and seaweed;
- back left: white salt-flat islet with sharp natural salt crystals;
- back right: blue-grey slate islet with stacked layers of slate.

Four weathered real lighthouses of painted masonry, with peeling paint, iron railings and glass lanterns, all lit: amber yellow on the front islet, magenta on the left, turquoise on the right, bone white in the back left. Each has a simple dark painted emblem on the tower: triangle, square, diamond, plus sign, in that order. Warm volumetric light beams cut through humid night air.
Small dome-shaped shelters of painted plaster and wood with glowing windows, in the colours shown. Real wooden plank footbridges with ropes and posts connect the islets, with planks painted in the colours shown.

Photorealistic textures: wet rock, foam at the shoreline, moss, wood grain, rust. Physically accurate lighting, moonlight versus warm lantern light, light sea haze. Shot on a full-frame cinema camera, 35mm lens, deep focus, fine film grain, natural colour grading. The sky on the left and centre stays clean and uncluttered.
No text, no logos, no people, no boats, no animals. 16:9, highest resolution.
```

### Foto `real-2` (editar `real-3`)
```text
Edit this exact photograph. Keep the camera, framing, islands, rocks, plants, lighthouses, moon, stars and water identical and in the same place.
Changes only: turn off every lighthouse lantern and remove all the light beams; remove all the dome shelters and all the footbridges, restoring natural rock, plants and open water behind them. The scene is now lit only by moonlight. Add a few low patches of real sea fog at the left and right edges and in the bottom corners.
Hyperrealistic, no text.
```

### Foto `real-1` (editar `real-2`)
```text
Edit this exact photograph. Keep the camera, framing, moon, stars and lighthouses identical and in the same place.
Change only the fog: a thick, dense, low bank of real sea fog now covers the water and almost all of the islands, lit from above by the moon. Only the upper half of the four unlit lighthouses rises above it. The fog surface has slow, large, natural spiral swirls, like vortices seen in clouds. The sky stays clear.
Hyperrealistic volumetric fog, no text.
```

**Antes de seguir:** pasar rápido de una foto a otra. Si las islas o los faros saltan de lugar, pedir de nuevo la edición; si no, los clips no van a empalmar.

## 2. Los videos
Configuración: **16:9**, la mayor resolución disponible y la misma duración para los tres. Subir la imagen inicial y la final de la tabla. Si la pantalla permite una sola imagen, subir la inicial: el prompt describe el final, aunque el empalme puede notarse.

### Clip A: la bruma se abre
```text
Hyperrealistic cinematic night footage, locked-off static camera on a tripod, no zoom, no pan, single continuous shot.
A dense bank of sea fog with large slow spiral swirls covers a small archipelago under a full moon; only the tops of four unlit lighthouses rise above it. A light breeze picks up: the fog curls, thins and drifts away towards the left and right edges with realistic fluid motion, gradually revealing five rocky islets from front to back: green reeds, red-orange coral rock, wet teal kelp, white salt crystals, blue-grey slate.
Small waves lap at the wet rocks with real foam, reeds bend in the wind, moonlight glitters on the dark water. Slow, mysterious, awe-inspiring. Natural physics, volumetric fog, realistic exposure, fine film grain.
Audio: gentle waves on rock, light wind, a distant low foghorn. No music, no voices.
```

### Clip B: se encienden los faros
```text
Hyperrealistic cinematic night footage, locked-off static camera on a tripod, no zoom, no pan, single continuous shot.
A moonlit archipelago of five rocky islets with four unlit weathered lighthouses. The lantern of the amber lighthouse in the foreground flickers and glows to life, then the magenta one on the left, the turquoise one on the right and the bone-white one in the back. Warm volumetric beams sweep slowly through the humid air and reflect on the wet rocks and the water.
As the light passes over each islet, it reveals small dome shelters whose windows light up one by one, and wooden plank footbridges with ropes appear plank after plank across the water until all the islets are connected. The last wisps of fog leave the frame.
Hopeful, warm, magical but physically believable. Realistic light falloff, reflections and textures, fine film grain.
Audio: gentle waves, the hum of each lantern switching on, soft wooden creaks. No music, no voices.
```

### Clip C: vuelve la bruma (cierra el ciclo)
```text
Hyperrealistic cinematic night footage, locked-off static camera on a tripod, no zoom, no pan, single continuous shot.
A moonlit archipelago connected by wooden footbridges, with four lit lighthouses and warm volumetric beams. The beams sweep slowly once. Then dense sea fog rolls in low over the water from both sides and from the foreground, with realistic fluid motion and large slow spiral swirls, swallowing the shelters, the bridges and the islets. The lanterns dim and go out one by one from back to front, until only the tops of the unlit lighthouses rise above the fog under the moon.
Quiet, dreamlike, unhurried. Natural physics, volumetric fog, realistic exposure, fine film grain.
Audio: gentle waves, light wind, a distant low foghorn. No music, no voices.
```

### Qué evitar
Si hay un campo de prompt negativo:

```text
text, letters, numbers, logo, watermark, people, faces, boats, birds, cartoon, illustration, flat colours, plastic look, miniature, toy, tilt-shift, camera movement, zoom, scene cut, time-lapse, flicker, extra islands, extra lighthouses, daylight, oversaturated colours
```

Si no lo hay, agregar al final de cada prompt: `No text, no people, no boats, no camera movement, no cuts.`

## 3. Qué revisar en cada resultado
- La cámara no se mueve y las islas no cambian de lugar.
- Hay cinco islas y cuatro faros de principio a fin, cada uno con su color.
- Parece una filmación, no una maqueta ni un dibujo.
- No aparece texto ni marca agregada por el modelo dentro de la escena.
- El último cuadro coincide con el primero del clip siguiente.

- **El emblema del faro ámbar es un triángulo liso.** El modelo tiende a dibujarle otro invertido adentro y queda igual al de una marca ajena.

## 4. Qué se usó
Se generaron las tres fotos (`real-1.jpg`, `real-2.jpg`, `real-3.jpg`) y el clip A (`a.mp4`), con el emblema corregido a mano. B y C no se hicieron.

La TV usa `web-client/intro.mp4` (los primeros 7 segundos de `a.mp4`, sin sonido), `web-client/islas.jpg` (`real-2.jpg` en 1920×1080) y `web-client/bruma.png` (la dibuja `tools/bienvenida.py`).
