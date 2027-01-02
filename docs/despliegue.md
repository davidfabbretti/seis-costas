# Despliegue

## En casa (LAN)
1. Copiar `.env.example` como `.env` y completar `PUBLIC_URL` con la IP de la PC en la red.
2. `docker compose up -d --build`
3. TV: `PUBLIC_URL/tv`. Celulares: escanear el QR.

Conviene reservar la IP de la PC en el router: si cambia, hay que actualizar `PUBLIC_URL`.

## En internet (Coolify, servidor condor3910)
Dominio de ejemplo: `seiscostas.aplicativos.com.ar`. Si se usa otro, reemplazarlo en todos los pasos.

```
TV y celulares ──https/wss──▶ Nginx VM 100 (10.10.0.10, TLS con Certbot)
               ──http/ws────▶ Traefik de Coolify VM 102 (10.10.0.30:80, elige por dominio)
               ──http/ws────▶ contenedor seis-costas (:8080)
```

### 1. DNS
Registro **A**, nombre `seiscostas`, a la IP pública del servidor. En Cloudflare, **DNS only** (nube gris).
Comprobar: `dig +short seiscostas.aplicativos.com.ar`.

### 2. Repositorio
La GitHub App de Coolify tiene que tener acceso al repositorio: GitHub → *Settings → Applications → (app de Coolify) → Configure → Repository access*.

### 3. Aplicación en Coolify
1. *+ Add Resource → Application → Private Repository (with GitHub App)*:
   - **Branch:** `main` · **Build Pack:** `Docker Compose` · **Base Directory:** `/`
   - **Docker Compose Location:** `/compose.coolify.yaml`
2. *Domains*, servicio `seis-costas`: `http://seiscostas.aplicativos.com.ar:8080`. Va con **http**, porque el certificado lo pone Nginx; `:8080` es el puerto del contenedor y no se escribe en el navegador. Sin `www` y sin redirección a https.
3. *Environment Variables*:
   ```
   PUBLIC_URL=https://seiscostas.aplicativos.com.ar
   TV_PAIRING_CODE=<10 caracteres o más>
   ```
   `PUBLIC_URL` sí va con **https** y sin puerto. Para generar el código: `openssl rand -hex 6`. Se escribe una sola vez en cada TV.
4. **Auto Deploy: desactivado.** Cada despliegue corta la partida unos segundos y la deja en pausa; conviene elegir cuándo.
5. *Deploy*. La primera vez tarda varios minutos. Tiene que quedar *healthy*.

No hace falta base de datos ni *Connect To Predefined Network*.

### 4. Nginx (VM 100)
Copiar `deploy/nginx.conf` a `/etc/nginx/sites-available/seis-costas`. A diferencia de los otros sitios del servidor, este necesita el bloque `/ws`: sin él, la página abre pero queda en "Reconectando…".

```bash
sudo ln -s /etc/nginx/sites-available/seis-costas /etc/nginx/sites-enabled/
sudo nginx -t && sudo nginx -s reload
sudo certbot --nginx -d seiscostas.aplicativos.com.ar
```

### 5. Verificar
```bash
curl -s https://seiscostas.aplicativos.com.ar/health     # ok
curl -s -o /dev/null -w '%{http_code}\n' --http1.1 -H 'Connection: Upgrade' -H 'Upgrade: websocket' \
  -H 'Sec-WebSocket-Version: 13' -H 'Sec-WebSocket-Key: c2Vpcy1jb3N0YXMtMTIzNA==' -m 3 https://seiscostas.aplicativos.com.ar/ws     # 101
```

Después, poner a propósito un código equivocado en `/tv` y mirar *Logs* en Coolify:
- `Código equivocado desde <tu IP pública>`: está bien.
- `… desde 10.10.0.10` (o cualquier dirección interna): Traefik no confía en Nginx y todos comparten el límite de 10 intentos por minuto, así que un extraño podría impedir que alguien entre. El juego funciona igual. Se corrige en *Servers → Proxy → Configuration*, agregando al `command` de Traefik `- '--entrypoints.http.forwardedHeaders.trustedIPs=10.10.0.10/32'` y reiniciando el proxy, lo que **corta unos segundos todos los sitios del servidor**.

### A tener en cuenta
- **Una sola instancia.** Las salas activas viven en memoria; dos copias sobre el mismo volumen se pisarían.
- **No publicar el puerto 8080.** Con `TRUST_PROXY=true` se confía en la dirección que informa el proxy; entrando directo se podría falsear.
- **Las partidas** están en el volumen `partidas` (`/data/games`), fuera de los backups de bases de Coolify. No se pierden al redesplegar.
- **La partida de casa y la de internet son distintas.** Cada servidor tiene las suyas, y también sus propios perfiles.
- **Los perfiles y resultados** están en `/data/perfiles.db`, en el mismo volumen. Al arrancar y cada 24 horas se copian a `/data/respaldo/perfiles.db`. Esa copia queda en el mismo disco: conviene llevarla afuera cada tanto con `docker cp <contenedor>:/data/respaldo/perfiles.db .`
- **Para restaurarla**, con el contenedor detenido: `docker cp perfiles.db <contenedor>:/data/perfiles.db`, arrancarlo y darle el archivo al usuario del servidor: `docker exec -u 0 <contenedor> chown app /data/perfiles.db`.
- **Volver a una versión anterior** a la de los perfiles: no puede abrir las partidas guardadas por esta, aunque tampoco las modifica.

## Pruebas
| Comando | Qué prueba |
|---|---|
| `./gradlew test` | Reglas, bots, guardado y servidor |
| `node tools/mesa.mjs <url> <código>` | Cuatro celulares y dos TV a la vez, con cortes y comandos repetidos |
| `node tools/smoke.mjs <url> <código> [contenedor]` | Partida completa; con contenedor, lo mata y reanuda |
| `node tools/e2e.mjs <url> <código> <carpeta>` | Pantallas de TV y celular en Chrome. Con un servidor recién creado y `BOT_DELAY_MS=20`; con la pausa normal de los bots la partida no termina a tiempo |
| `swift tools/safari.swift <url> <código>` | Entrar a una sala con el motor de Safari, pasando por «Cómo se juega» (solo en macOS) |
| `tools/nube.sh` | Despliegue de la nube en esta PC: Nginx → Traefik → contenedor, con HTTPS y WSS |

`mesa`, `smoke` y `e2e` crean salas de prueba, que quedan guardadas, y `smoke` puede reiniciar el contenedor: no correrlos contra el servidor donde se está jugando.
