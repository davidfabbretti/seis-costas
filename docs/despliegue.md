# Despliegue

## En casa (LAN)
1. Copiar `.env.example` como `.env` y completar `PUBLIC_URL` con la IP de la PC en la red.
2. `docker compose up -d --build`
3. TV: `PUBLIC_URL/tv`. Celulares: escanear el QR.

Conviene reservar la IP de la PC en el router: si cambia, hay que actualizar `PUBLIC_URL`.

## En internet (Coolify)
Hace falta un dominio que apunte al servidor y que Coolify tenga acceso al repositorio.

1. Crear una aplicación desde el repositorio con el tipo de build **Docker Compose** y el archivo `/compose.coolify.yaml`.
2. Asignar el dominio al servicio `seis-costas` indicando el puerto interno: `https://juego.ejemplo.com:8080`. Los usuarios entran sin el puerto.
3. Cargar las variables:
   - `PUBLIC_URL=https://juego.ejemplo.com` (sin puerto)
   - `TV_PAIRING_CODE`: 10 caracteres o más, difícil de adivinar. Con `https://`, el servidor no arranca con uno más corto.
4. Desplegar y abrir `https://juego.ejemplo.com/tv`.

A tener en cuenta:
- **Una sola instancia.** La partida activa vive en memoria; dos copias sobre el mismo volumen se pisarían.
- **No publicar el puerto 8080.** Con `TRUST_PROXY=true` se confía en la dirección que informa el proxy; entrando directo se podría falsear.
- **Si hay otro proxy delante** (por ejemplo, Cloudflare), el límite de intentos de códigos cuenta por la dirección de ese proxy y lo comparten varios usuarios.
- **Un redespliegue corta la partida** unos segundos: vuelve en pausa y se reanuda desde la TV.
- **Copia de respaldo:** las partidas están en el volumen `partidas`, en `/data/games`.

## Pruebas
| Comando | Qué prueba |
|---|---|
| `./gradlew test` | Reglas, bots, guardado y servidor |
| `node tools/mesa.mjs <url> <código>` | Cuatro celulares y dos TV a la vez, con cortes y comandos repetidos |
| `node tools/smoke.mjs <url> <código> [contenedor]` | Partida completa; con contenedor, lo mata y reanuda |
| `node tools/e2e.mjs <url> <código> <carpeta>` | Pantallas de TV y celular en Chrome |
| `tools/nube.sh` | Despliegue de la nube en esta PC, con HTTPS y WSS |

`mesa`, `smoke` y `e2e` abren una partida nueva y dejan en segundo plano la que esté activa: no correrlos contra el servidor donde se está jugando.
