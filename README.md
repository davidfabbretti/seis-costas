# Seis Costas

Juego de mesa digital para cuatro. **La TV muestra el tablero y cada celular es el mando y la mano privada de su jugador.** No hay que instalar nada: todo corre en el navegador.

Cuatro familias de fareros se reparten un archipiélago cubierto por una bruma que se desplaza. Se juntan recursos con los dados, se comercia, se tienden pasarelas y se levantan refugios y faros. Gana quien llega a 10 puntos en su turno.

![Lámina de diseño: islotes, recursos y piezas](docs/diseno/lamina.png)

## Qué tiene
- De una a cuatro personas; los lugares libres los ocupan bots. Siempre juega al menos un celular.
- Intercambios entre jugadores y con el banco, cartas de desarrollo y dos logros de 2 puntos.
- Se pueden tener varias salas a la vez, cada una con su código: por ejemplo, dos mesas con dos TV.
- Si a alguien se le corta la conexión, vuelve a su lugar. Si tarda más de un minuto, un bot juega por él hasta que regrese.
- La partida se guarda sola y se puede reanudar después de apagar el servidor.
- Desde la TV se puede terminar una partida sin completarla: queda sin ganador.
- Al terminar, la TV muestra quién ganó y ofrece otra partida con la misma mesa, sin volver a escanear, o ir al menú.
- Cada nombre es un perfil que se conserva entre partidas. El menú de la TV muestra el ranking, sin bots. También se puede jugar como invitado.
- Las instrucciones del juego están en `/instrucciones`, en el menú de la TV y en «Ayuda» en el celular.
- Funciona sin internet dentro de la red de casa.

## Jugar en casa
Hace falta una PC con Docker, conectada a la misma red que la TV y los celulares.

1. Copiar la configuración y completar la IP de la PC y un código a elección:
   ```bash
   cp .env.example .env
   ```
2. Levantar el servidor:
   ```bash
   docker compose up -d --build
   ```
3. En el navegador de la TV, abrir `http://<IP de la PC>:8080/tv` y poner el código.
4. Elegir **Crear sala** y escanear el QR con cada celular.
5. Poner bots en los lugares libres y tocar **Empezar**.

Para jugar por internet, ver [docs/despliegue.md](docs/despliegue.md).

## Cómo está hecho
Un servidor central tiene la única copia de la partida y valida cada jugada. La TV y los celulares se conectan por WebSocket y solo muestran lo que les corresponde: las manos nunca llegan a la TV.

| Carpeta | Contenido |
|---|---|
| `core-protocol` | Mensajes y vistas |
| `core-engine` | Reglas, en Kotlin puro |
| `core-ai` | Bots |
| `core-persistence` | Guardado de partidas |
| `core-profiles` | Perfiles y resultados, en SQLite |
| `server-app` | Servidor Ktor |
| `web-client` | Páginas de la TV y del celular, en JavaScript sin framework |
| `tools` | Pruebas de punta a punta |
| `android-tv` | App opcional para Android TV: abre la página de la TV |
| `deploy` | Nginx para el despliegue en internet |

Documentación: [reglas](docs/reglas-motor.md) · [contratos y protocolo](docs/fase-1-contratos.md) · [identidad](docs/identidad.md) · [despliegue](docs/despliegue.md) · [app de Android TV](docs/android-tv.md)

## Desarrollo
Con JDK 21:

```bash
./gradlew test               # reglas, bots, guardado y servidor
./gradlew :server-app:run    # servidor en http://localhost:8080; el código de la TV sale en la consola
```

Las pruebas por red y de pantallas necesitan Node 22 o superior y están explicadas en [docs/despliegue.md](docs/despliegue.md#pruebas). Cada regla tiene un ID (por ejemplo, `L2`) que citan sus tests.

## Identidad
Seis Costas es un juego original del género de colonización y comercio. El nombre, los textos, el arte y los mapas son propios.

## Licencia
© 2026 David Fabbretti.

El código, incluidos los dibujos que genera, se publica bajo la [GNU Affero General Public License v3.0](LICENSE) (`AGPL-3.0-only`). Quien lo modifique y lo distribuya u ofrezca por internet tiene que publicar sus cambios con la misma licencia.

El nombre «Seis Costas» y los materiales de identidad (`docs/identidad.md`, `docs/diseno/`, `web-client/bienvenida.mp4`, `web-client/regreso.mp4`, el logo de HD Soluciones en `web-client/tv.html`, `web-client/faros.jpg` y `web-client/bruma.png`) no están incluidos: todos los derechos reservados. Una versión modificada tiene que usar otro nombre.
