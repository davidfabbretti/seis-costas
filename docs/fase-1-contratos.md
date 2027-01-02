# Fase 1: plan y contratos

Los IDs entre paréntesis remiten a `reglas-motor.md`; los nombres, a `identidad.md`.

## 1. Módulos
| Módulo | Contenido | Depende de | Agente |
|---|---|---|---|
| `:core-protocol` | Vocabulario, acciones, mensajes y vistas serializables. Kotlin puro | — | 1 |
| `:core-engine` | Reglas, tablero, estados y proyección de vistas. Kotlin puro | protocol | 1 |
| `:core-ai` | Bots | engine | 2 |
| `:core-persistence` | Autoguardado y formato de los resultados | engine | 1 |
| `:core-profiles` | Perfiles y resultados en SQLite | persistence | 1 |
| `:server-app` | Ktor, sesiones, proyecciones, web estática | todos los `core` | 1 |
| `web-client/` | Páginas de la TV (`tv.*`) y del celular (`phone.js`), con tablero y conexión compartidos. Sin CDN | protocolo JSON | 3, 4, 5 |

Los clientes solo conocen el protocolo JSON: no replican reglas ni calculan legalidad. La excepción es la tabla de costos que se muestra como ayuda (`COSTS`, reglas B1 a B4).

## 2. Interfaces internas
```kotlin
interface GameEngine {
    fun apply(state: GameState, actor: PlayerId, action: Action): EngineResult
    fun legalActions(state: GameState, actor: PlayerId): LegalActions
}
sealed interface EngineResult {
    data class Ok(val state: GameState, val events: List<GameEvent>) : EngineResult
    data class Rejected(val code: String, val ruleId: String?) : EngineResult
}
interface Bot {
    /** null: no hay nada que hacer o espera respuesta a su oferta. waited: esa espera ya venció. */
    fun choose(view: PrivatePlayerState, waited: Boolean = false): PlayerAction?
}
interface GameStore {
    fun save(snapshot: SaveFile)
    fun load(gameId: String): SaveFile?
}
```
- `GameState` es inmutable e incluye el estado del generador aleatorio; no hay azar fuera de él.
- Los bots reciben solo su vista privada, así no pueden hacer trampa.
- `Bot` y `GameStore` son bloqueantes; el servidor los ejecuta fuera del hilo de red (`Dispatchers.Default` e `IO`).
- Cada partida procesa sus comandos en una cola única: aplicar, guardar y recién entonces difundir.

## 3. Fases
| Fase | Acciones | Sigue |
|---|---|---|
| `LOBBY` | unirse, agregar bot, iniciar | `SETUP_SHELTER` |
| `SETUP_SHELTER` / `SETUP_WALKWAY` | colocar (X1, P2) | se alternan; al final `PRE_ROLL` |
| `PRE_ROLL` | tirar, jugar carta (T2) | `TRADE`, o con 7 `DISCARD` / `MOVE_MIST` |
| `DISCARD` | descartan a la vez quienes deban (L2) | `MOVE_MIST` |
| `MOVE_MIST` | elegir hexágono (L3) | `STEAL`, o `resumePhase` si no hay a quién robar |
| `STEAL` | elegir jugador (L4) | `resumePhase` |
| `TRADE` | ofertas, banco, puertos, carta | `BUILD` |
| `BUILD` | construir, comprar, carta | `PRE_ROLL` del siguiente |
| `GAME_OVER` | la TV pide otra partida (`REMATCH`) | `SETUP_SHELTER` |

- `resumePhase` es `TRADE` tras un 7 (L5) y la fase de origen tras un Vigía (D3).
- No se vuelve de `BUILD` a `TRADE` (T1). `END_TURN` vale en ambas.
- Con pasarelas gratis pendientes solo se acepta `BUILD_WALKWAY` (X11).
- Robar es opcional (L4): `STEAL` con `targetId: null` lo omite.
- `LOBBY`, pausa y conexión los maneja el servidor; el motor empieza en `SETUP_SHELTER`.
- La victoria se evalúa al comenzar el turno y tras cada acción del jugador activo (V3).
- `GAME_OVER` con `winnerId: null` es una partida terminada antes de tiempo (X13).
- `paused` es una marca aparte: bloquea acciones y detiene los plazos.

## 4. Tablero
- Hexágonos de lado plano arriba, coordenadas axiales `(q, r)` y radio configurable; el base es 2: 19 hexágonos, 54 vértices y 72 aristas.
- El servidor asigna IDs enteros estables a hexágonos, vértices y aristas, y envía posiciones normalizadas. Los clientes no calculan geometría ni legalidad.
- Puertos (X9): las 30 aristas costeras se numeran en sentido horario desde el norte; se usan `0, 4, 7, 10, 13, 17, 20, 23, 27`. Ningún par comparte vértice.

## 5. Conexión
| Endpoint | Uso |
|---|---|
| `POST /api/tv/pair` | Código de emparejamiento → `tvToken` |
| `GET /api/games` | La TV lista las salas: `gameId`, `joinCode`, `names`, `savedAt`, `finished` y `live`, que marca las que tienen alguna pantalla conectada. El menú consulta cada 3 s |
| `POST /api/games` | La TV crea una sala, o entra a una existente con `resume` → `gameId`, `joinCode`, `joinUrl`, `qr` (filas de 0 y 1). Nunca cierra las demás |
| `POST /api/games/{gameId}/end` | La TV termina una partida sin ganador (X13), esté abierta o guardada. Repetirlo no cambia nada |
| `GET /api/ranking` | La TV pide los 10 primeros: `position`, `name`, `wins`, `games`, `average`. Ver sección 12 |
| `POST /api/join` | `joinCode`, `name`, `guest` (por defecto `true`) y `confirmed` (por defecto `false`) → `gameId`, `playerId`, `playerToken`. Ver sección 12 |
| `GET /j/{joinCode}` | Página del celular (destino del QR) |
| `GET /tv` | Página de la TV |
| `GET /instrucciones` | Cómo se juega |
| `GET /app` | Descarga de la app de Android TV y cómo instalarla |
| `GET /assets/{file}` | Archivos de los clientes, de una lista cerrada |
| `GET /health` | Control de Docker |
| `GET /api/info` | `{"app":"seis-costas","protocol":1}`, sin credenciales: identifica al servidor |
| `/ws` | Canal bidireccional |

- El QR se arma con `PUBLIC_URL`. El código para emparejar la TV se configura con `TV_PAIRING_CODE`.
- Las llamadas de la TV llevan `Authorization: Bearer <tvToken>`. Diez códigos errados por minuto desde una misma dirección devuelven 429.
- Una partida terminada no se puede reanudar: `resume` devuelve 404. Mientras siga abierta en la TV se puede jugar otra con `REMATCH`.
- Puede haber varias salas activas a la vez, independientes entre sí. `joinCode` identifica la sala y no se repite entre las activas. Al arrancar, el servidor carga en pausa todas las que no terminaron; si una está dañada, sigue con el resto.
- Un mismo perfil puede tener asiento en varias salas, pero uno solo en cada una.
- Los tokens viajan en el primer mensaje del WebSocket, no en la URL. El servidor guarda solo su hash.
- El celular conserva `gameId`, `playerId` y `playerToken` en `localStorage`, de sus últimas 10 salas: al volver a escanear una, recupera su asiento. Una conexión nueva reemplaza a la anterior del mismo asiento.

## 6. Protocolo WebSocket
Del cliente al servidor:
```json
{"v":1,"type":"hello","gameId":"g1","role":"PLAYER","token":"..."}
```
```json
{"v":1,"type":"command","gameId":"g1","cmdId":"c-81","action":{"type":"BUILD_SHELTER","vertexId":17}}
```
Del servidor al cliente:
```json
{"v":1,"type":"state","gameId":"g1","rev":142,"view":{}}
```
```json
{"v":1,"type":"ack","gameId":"g1","cmdId":"c-81","rev":143}
```
```json
{"v":1,"type":"reject","gameId":"g1","cmdId":"c-81","code":"TOO_CLOSE","ruleId":"B6"}
```
- Se envía el estado completo en cada cambio; el cliente descarta un `rev` menor al que ya recibió en esa misma conexión.
- Cierres: `4400` mensaje inicial inválido, `4401` token inválido, `4404` partida no activa, `4408` cliente lento y `4409` reemplazada por otra conexión (no reconectar).
- Una sala se cierra al terminarla antes de empezar, o cuando su partida terminó, no queda nadie conectado y se abre otra sala. Cerrada no acepta conexiones (`4404`) ni comandos y no vuelve a guardarse; el celular muestra la entrada para poner otro código.
- Un comando recibido se completa aunque se corte la conexión que lo mandó.
- Repetir un `cmdId` devuelve la respuesta original sin volver a aplicar la acción.
- El actor sale del token, nunca del mensaje.

| Rol | Acciones |
|---|---|
| Jugador | `PLACE_SHELTER`, `PLACE_WALKWAY`, `ROLL`, `DISCARD`, `MOVE_MIST`, `STEAL`, `BANK_TRADE`, `OFFER_CREATE`, `OFFER_ACCEPT`, `OFFER_REJECT`, `OFFER_CANCEL`, `START_BUILD`, `BUILD_WALKWAY`, `BUILD_SHELTER`, `BUILD_LIGHTHOUSE`, `BUY_CARD`, `PLAY_CARD`, `END_TURN`, `CHAT` |
| TV | `ADD_BOT`, `START_GAME`, `PAUSE`, `RESUME`, `SEAT_TO_BOT`, `REMATCH` |

### Chat
```json
{"type":"CHAT","text":"¿Alguien tiene sal?"}
```
- Lo manda un jugador desde su celular, en cualquier fase, también en la sala de espera, en pausa o con la partida terminada. Lo ve toda la sala y no es una jugada: no cambia plazos ni turnos. Los bots no escriben ni leen.
- Hasta 120 letras, sin saltos de línea; vacío o más largo devuelve `BAD_TEXT`. Más de 5 mensajes en 10 s del mismo asiento devuelve `CHAT_TOO_FAST`.
- El servidor conserva los últimos 30 en memoria: no van al autoguardado y se pierden al reiniciarlo. Siguen si se juega otra partida en la sala.
- El celular avisa los nuevos y cuenta los no leídos; la TV deja a la vista los últimos: dos en la sala de espera y, en la partida, los que entren debajo de las últimas jugadas.

### Ofertas
```json
{"type":"OFFER_CREATE","to":null,"give":{"REED":1},"want":{"SALT":1}}
```
- `to: null` es la mesa. Solo en `TRADE`; una parte es siempre el jugador activo (M1) y ambos lados llevan recursos (X8).
- Una oferta abierta por jugador. La primera aceptación válida la cierra; todas caducan al salir de `TRADE`.
- Se revalidan ambas manos al aceptar. Si falta algo, el motivo se informa solo al dueño de esa mano.

## 7. Vistas
**`PublicTvState`**: `rev`, `phase`, `paused`, `turn`, `activePlayerId`, `dice`, `board`, `bank`, `deckCount`, `offers`, `log`, `remainingMs` (plazo restante al emitir), `winnerId`, `chat[]` (`n`, `from`, `text`) y `players[]` con `name`, `color`, `connected`, `isBot`, `resourceCount`, `cardCount`, `lookoutsPlayed`, `publicPoints`, `hasGreatCrossing`, `hasCoastGuard`, `crossingLength` (pasarelas seguidas, V1).

**`PrivatePlayerState`**: `public` (lo anterior) más `playerId`, `hand`, `cards[]` (`id`, `kind`, `boughtOnTurn`, `isRevealed`, `playable`), `totalPoints`, `mustDiscard` y `legal` (vértices, aristas, hexágonos y acciones disponibles).

- Las vistas se construyen campo por campo desde `GameState`; nunca se serializa el estado interno.
- El log público dice que hubo un robo, no qué recurso. Lo ven solo los dos implicados.
- El orden del mazo y el azar no salen del servidor.

## 8. Autoguardado
```json
{"schemaVersion":2,"gameId":"g1","rev":143,"savedAt":"2026-12-29T15:35:00Z","joinCode":"ABC234","started":true,"seats":[],"state":{},"matchId":"…","pending":[]}
```
- `/data/games/{gameId}.json`, en un volumen de Docker.
- Escribir temporal en la misma carpeta, sincronizar a disco, conservar el anterior como `.bak` y reemplazar de forma atómica.
- Al cargar: validar esquema, migrar y verificar invariantes (19 cartas por recurso, piezas por jugador). Si falla, se aparta como `.corrupt` y se prueba `.bak`. Un esquema más nuevo que el conocido se rechaza sin tocar el archivo.
- Tras reiniciar, la partida vuelve en pausa.
- El esquema 2 agrega `matchId`, `pending` y, por asiento, `profileId`, `turns` y `botTurns` (sección 12). Los del esquema 1 se cargan con sus asientos como invitados.

## 9. Plazos (configurables)
| Situación | Plazo | Resultado |
|---|---|---|
| Jugador desconectado | 60 s | Un bot ocupa el asiento; al volver, lo recupera |
| Descarte pendiente | 90 s | Un bot resuelve solo ese descarte |
| Oferta de un bot sin respuesta | 20 s | El bot la cancela |

- Un jugador conectado no tiene límite de turno; la TV puede ceder su asiento a un bot y el jugador lo recupera al reconectarse.
- La pausa detiene los plazos; al reanudar empiezan de nuevo.
- Sin TV ni celulares conectados, la partida se pausa sola.
- X14: con la TV pero sin ningún celular jugando, nada avanza y `paused` sigue en `false`; los clientes lo deducen de `connected` e `isBot`. Al volver un celular sigue sola, con los plazos desde cero.
- En el lobby, un asiento libre tiene nombre vacío. `START_GAME` exige los cuatro ocupados y un celular conectado. `ADD_BOT`, `START_GAME` y `SEAT_TO_BOT` responden `PHONE_REQUIRED` si dejarían la mesa sin ninguno (X14).
- `SEAT_TO_BOT` lleva `seat` y `on` (por defecto `true`). Con `on: false` la persona recupera su asiento sin reconectarse; exige que su celular esté conectado (`SEAT_OFFLINE`) y no vale para un bot fijo (`SEAT_IS_BOT`). En las vistas, un asiento cedido es `isBot` y `connected` a la vez.
- `REMATCH` solo vale en `GAME_OVER` (`WRONG_PHASE`) y con un celular conectado (`PHONE_REQUIRED`, X14). Empieza enseguida otra partida, con tablero, mazo y primer jugador nuevos, en la misma sala: conserva `gameId`, `joinCode`, asientos, nombres, bots y credenciales, así nadie vuelve a escanear. El autoguardado de la partida terminada se reemplaza.

## 10. Configuración
| Variable | Uso |
|---|---|
| `PUBLIC_URL` | Dirección que usan la TV y el QR. Con `https://`, los clientes usan `wss://` |
| `TV_PAIRING_CODE` | Código para emparejar la TV. Con `https://` es obligatorio y de 10 caracteres o más |
| `TRUST_PROXY` | `true` solo si hay un proxy delante y el puerto no está publicado: el límite de intentos usa la última dirección pública de `X-Forwarded-For` |

Una sola instancia por volumen: las salas activas viven en memoria. Despliegue: `docs/despliegue.md`.

## 11. Handoff
| Orden | Entrega | Recibe | Se acepta cuando |
|---|---|---|---|
| 1 | `:core-protocol` | 3, 4, 5 | Los ejemplos JSON van y vuelven sin pérdida |
| 2 | `:core-engine` | 2, servidor | Hay un test por ID de regla aplicable |
| 3 | `:core-ai` | servidor | 1.000 partidas entre bots terminan sin acciones inválidas |
| 4 | `:core-persistence`, `:server-app`, Docker | 3, 5, 6 | Se reanuda tras matar el proceso; ninguna vista filtra datos ajenos |
| 5 | `web-client/` | 6 | Se completa una partida con un celular y tres bots |
| 6 | Página de la TV | 6 | Se navega solo con las flechas del control y se ve fluida en una TV real |
| 7 | Integración | usuario | Cuatro celulares y una TV terminan una partida con cortes de red |

5 y 6 pueden avanzar en paralelo con estados de ejemplo una vez entregado el orden 1.

## 12. Perfiles y resultados
- El nombre es el perfil. Se compara sin mayúsculas, tildes ni espacios repetidos (la ñ se distingue) y se muestra como se escribió la primera vez. Los bots y los invitados no tienen perfil.
- Con `guest: false`, `POST /api/join` primero valida `joinCode` y después puede responder 409:

| Código | Significado |
|---|---|
| `NAME_NEW` | No existe; con `confirmed: true` se crea |
| `NAME_KNOWN` | Existe; trae `name` y `games` (partidas jugadas). Con `confirmed: true` se usa |
| `NAME_SEATED` | Ese perfil ya ocupa un asiento. El nombre nunca recupera un asiento: solo `playerToken` |
| `PROFILES_UNAVAILABLE` | La base no responde; se puede entrar como invitado |

- **Resultado:** al terminar con ganador, si hay al menos un perfil en la mesa: `matchId`, fecha y, por asiento, `kind` (`PROFILE`, `GUEST`, `BOT`), perfil, puntos totales, si ganó, `turns` y `botTurns`. Un turno cuenta para el bot si el bot lo terminó. X13 no genera resultado.
- `matchId` cambia al empezar y en cada `REMATCH`.
- El resultado se guarda en `pending` en la misma escritura que termina la partida; después pasa a SQLite y se quita. Si falla, se reintenta cada 30 s y al arrancar. Repetir un `matchId` no cambia nada.
- **Base:** `/data/perfiles.db`; copia diaria en `/data/respaldo/perfiles.db`. Si a la base le faltan perfiles que están en la copia, la copia se aparta como `perfiles-anterior-*.db` y no se pisa. Si falla, las partidas siguen.
- **Ranking** (decidido por el usuario el 2026-12-30): por partidas ganadas y, si empatan, por promedio de puntos totales. Quienes empatan en ambos comparten el puesto. Solo entran perfiles.
  - Cuentan las partidas con al menos dos personas, sean perfiles o invitados. Una persona es quien terminó al menos un turno propio.
  - Una victoria no cuenta si un bot terminó más de la mitad de los turnos de quien ganó; la partida sí figura como jugada.
  - Se calcula al pedirlo, desde los resultados guardados. Exige la credencial de la TV, para no mostrar los nombres a cualquiera en internet.
