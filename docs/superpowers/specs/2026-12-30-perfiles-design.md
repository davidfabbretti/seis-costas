# Perfiles de jugadores por nombre: diseño

Estado: aprobado el 2026-12-30. Lo marcado **(propuesta)** es del diseño, no un pedido del usuario.

## Intención
Que cada persona tenga un perfil que se conserve entre partidas, como base de un ranking futuro en el que los bots no participan.

**Decidido por el usuario:** el perfil se identifica solo con el nombre (se descartó el correo, y con él los códigos y Google), se puede jugar como invitado, los datos van en SQLite en el propio servidor y los bots no entran en el ranking.

## Alcance
**Incluye:** perfil por nombre, invitado y registro de resultados. Funciona igual en casa, sin internet, y en la nube; cada servidor tiene sus propios perfiles.

**No incluye:** pantalla ni fórmula del ranking (etapa siguiente), contraseñas o PIN, cambiar de nombre, unir o borrar perfiles.

**Límite aceptado:** sin clave, cualquiera que entre a una partida puede usar el nombre de otro y sumar a su perfil.

**Sería un fracaso si:** una falla de la base impide jugar, o el nombre permite ver la mano de otro.

## Alternativas
| Alternativa | A favor | En contra |
|---|---|---|
| **Solo el nombre (elegida)** | Entrar es igual de rápido que hoy, sin configurar nada | No impide usar el nombre de otro |
| Correo con código, y Google | El perfil es realmente de su dueño | Exige cuentas externas e internet; descartada por el usuario |

Para guardar, SQLite (elegida antes) frente a JSON: garantiza nombres únicos y el ranking sale de una consulta.

## Lo que ve el jugador
```
          Seis Costas
  Tu nombre [ David______ ]
  [ Entrar                ]
  [ Jugar como invitado   ]   No suma al ranking
```
- El celular recuerda el último nombre, como hoy.
- La primera vez que se usa un nombre en ese celular, pide una confirmación **(propuesta)**. Evita perfiles duplicados por un error de tipeo y avisa si el nombre ya es de otra persona:
  - Nombre nuevo: «“David” es un nombre nuevo. ¿Creamos tu perfil?»
  - Nombre existente: «“David” ya jugó 5 partidas acá. ¿Sos vos?» → «Sí, soy yo» / «Usar otro nombre».
- La TV y el resto del juego no cambian.

## Reglas
- De 1 a 16 caracteres, como hoy. Es el mismo perfil sin importar mayúsculas, tildes ni espacios repetidos; la ñ se distingue de la n. Se muestra como se escribió la primera vez.
- **Un perfil ocupa un solo asiento por partida.** Si el nombre ya está sentado, se rechaza y se pide otro. El nombre nunca sirve para recuperar un asiento: para eso sigue haciendo falta la credencial guardada en el celular. Si no, cualquiera podría ver la mano de otro.
- El invitado no tiene perfil ni control de nombre.
- El perfil se crea al sentarse.

## Resultados
Al terminar una partida con ganador se guarda una vez: identificador, fecha y, por asiento, perfil (o ninguno), si era humano, invitado o bot, puntos totales, si ganó, turnos y cuántos de ellos terminó un bot en su lugar **(propuesta)**.

- Se guardan hechos, no puntajes: la fórmula se decide después sin perder historia.
- Las partidas terminadas sin ganador (X13) y las que no tienen ningún perfil no se guardan **(propuesta)**.
- Cada partida lleva un `matchId`, nuevo al empezar y en cada revancha, porque `REMATCH` conserva `gameId`. Guardar dos veces el mismo no cambia nada.
- Primero se guarda la partida en JSON y después el resultado en SQLite. Si lo segundo falla, se reintenta periódicamente, antes de la revancha y al arrancar. Si sigue fallando, el resultado queda pendiente en el guardado de la sala.

## Construcción
- **Módulo nuevo `:core-profiles`** (Kotlin, sin Ktor): perfiles y resultados sobre SQLite. Lo usa `:server-app`. El motor, los bots y el protocolo WebSocket no cambian.
- **Base:** `/data/perfiles.db`, en el volumen actual, con versión de esquema. Una copia diaria consistente en `/data/respaldo/perfiles.db`, para llevar fuera del servidor.
- **Guardado de partida:** `Seat` suma `profileId`, turnos y turnos de bot; `SaveFile`, `matchId` y resultados pendientes. Son opcionales: los guardados actuales cargan igual, con sus asientos como invitados. Una partida en curso sin `matchId` recibe uno al cargarla.
- **`POST /api/join`** suma dos campos opcionales: `guest` (por defecto `true`, así `smoke` y `mesa` siguen igual) y `confirmed` (por defecto `false`). Primero se valida el código de la partida, para no revelar nombres a extraños. Respuestas 409 nuevas:

| Código | Significado |
|---|---|
| `NAME_NEW` | No existe; repetir con `confirmed: true` para crearlo |
| `NAME_KNOWN` | Existe; incluye `games`, las partidas jugadas; repetir con `confirmed: true` |
| `NAME_SEATED` | Ese perfil ya está en la partida |
| `PROFILES_UNAVAILABLE` | La base no responde: se ofrece entrar como invitado |

- Si la base falla, se registra el error y las partidas siguen.
- No hay variables de configuración nuevas.

## Pruebas
- Perfiles: equivalencia de nombres, alta, resultado repetido y base dañada.
- Servidor: nombre nuevo, conocido y ya sentado; invitado; mesa mixta; revancha; caída entre los dos guardados; guardado anterior a este cambio.
- `tools/e2e.mjs`: ingreso, confirmación e invitado en vertical.

## Documentos por actualizar
Primero `docs/fase-1-contratos.md`; después `docs/despliegue.md` (respaldo), `CLAUDE.md` (decisión cerrada nueva) y `README.md`.

## Queda a criterio de quien construya
Biblioteca de SQLite (consultando su documentación vigente), tablas, frecuencia de reintentos, textos exactos y estilo, dentro de `docs/identidad.md`.
