# App de Android TV (etapa futura)

Un contenedor mínimo que abre la página `/tv` del servidor. Todavía no existe: este documento fija qué hace cada parte. La página ya cumple lo suyo y sigue funcionando igual en un navegador.

## Qué hace la app
1. **Primera vez:** pide la dirección del servidor (por ejemplo `http://192.168.0.10:8090`), consulta `GET /api/info` y la acepta si responde `"app":"seis-costas"`. La guarda y permite cambiarla.
2. Abre `<dirección>/tv` en un WebView a pantalla completa. El emparejamiento, el menú y el juego son los de la página.
3. Si no puede cargar la página, muestra un aviso con «Reintentar» y «Cambiar dirección».

La app no contiene reglas, textos del juego ni una copia de la página: al actualizar el servidor, se actualiza la TV.

## Contrato entre la app y la página
| Dirección | Mecanismo | Uso |
|---|---|---|
| App → página | `window.seisCostas.back()` | Botón Atrás. Devuelve `true` si la página lo resolvió; `false` si la app puede cerrarse |
| Página → app | `window.SeisCostasApp.postMessage(texto)` | `{"type":"awake","on":true}` mantiene la pantalla encendida; `false` la deja descansar |

- Si `window.seisCostas` no existe (página sin cargar), Atrás cierra la app.
- La app descarta los tipos de mensaje que no conoce, y vuelve a `on: false` cada vez que carga una página.
- Atrás cancela una pregunta abierta, vuelve de las instrucciones, y desde la sala, la pausa o el final lleva al menú. Con la partida en curso no sale: avisa que primero hay que pausar. En el navegador hace lo mismo la tecla Escape.

## Configuración necesaria
- **WebView:** activar JavaScript y `setDomStorageEnabled(true)` (ahí queda el emparejamiento), y `setMediaPlaybackRequiresUserGesture(false)` (la bienvenida arranca sola).
- **Puente:** `WebViewCompat.addWebMessageListener` con el nombre `SeisCostasApp` y como único origen permitido el del servidor, registrado antes de cargar la página. Comprobar `WebViewFeature.WEB_MESSAGE_LISTENER`; si falta, la página se arregla sola con su video mudo. No usar `addJavascriptInterface`.
- **Pantalla encendida:** `FLAG_KEEP_SCREEN_ON`.
- **Navegación:** solo dentro del origen del servidor. El enlace a HD Soluciones no se abre en la app.
- **http en la red local:** desde Android 9 está bloqueado por defecto, y la configuración de red admite direcciones puntuales, no rangos. Como la dirección la escribe el usuario, hay que habilitarlo para toda la app, o usar solo la dirección https.
- **Manifiesto:** `LEANBACK_LAUNCHER`, `android.software.leanback`, `android.hardware.touchscreen` con `required="false"` y un banner de 320 × 180 px con el nombre del juego.

## Por decidir al empezar
- Instalación directa o publicación en Google Play.
- Versión mínima de Android, según las TV donde se use.
- Ícono y banner, con la identidad de `docs/identidad.md`.

Fuentes consultadas el 2026-12-30 en developer.android.com: puente de WebView, primeros pasos y lista de publicación de TV, configuración de seguridad de red y pantalla encendida.
