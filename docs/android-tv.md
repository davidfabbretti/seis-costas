# App de Android TV

Un contenedor mínimo que abre la página `/tv` del servidor. Es opcional: la página sigue funcionando igual en un navegador.

## Qué hace la app
1. **Primera vez:** pide la dirección del servidor (por ejemplo `http://192.168.0.10:8090`), consulta `GET /api/info` y la acepta si responde `"app":"seis-costas"`. La guarda y vuelve a comprobarla cada vez que se abre.
2. Abre `<dirección>/tv` en un WebView a pantalla completa. El emparejamiento, el menú y el juego son los de la página.
3. Si no puede cargar la página, muestra un aviso con «Reintentar» y «Cambiar dirección».
4. En el menú, Atrás pregunta si salir, volver o cambiar de servidor.

La app no contiene reglas, textos del juego ni una copia de la página: al actualizar el servidor, se actualiza la TV.

## Contrato entre la app y la página
| Dirección | Mecanismo | Uso |
|---|---|---|
| App → página | `window.seisCostas.back()` | Botón Atrás. Devuelve `true` si la página lo resolvió; `false` si la app puede preguntar si salir |
| Página → app | `window.SeisCostasApp.postMessage(texto)` | `{"type":"awake","on":true}` mantiene la pantalla encendida; `false` la deja descansar |

- Si `window.seisCostas` no existe (página sin cargar), Atrás también hace esa pregunta; en las pantallas propias de la app, la cierra.
- La app descarta los tipos de mensaje que no conoce, y vuelve a `on: false` cada vez que carga una página.
- Atrás cancela una pregunta abierta, vuelve de las instrucciones, y desde la sala, las opciones en pausa o el final lleva al menú. Con la partida en curso no sale: abre y cierra las opciones, donde se puede pausar. En el navegador hace lo mismo la tecla Escape.

## Configuración necesaria
- **WebView:** activar JavaScript y `setDomStorageEnabled(true)` (ahí queda el emparejamiento), y `setMediaPlaybackRequiresUserGesture(false)` (la bienvenida arranca sola).
- **Puente:** `WebViewCompat.addWebMessageListener` con el nombre `SeisCostasApp` y como único origen permitido el del servidor, registrado antes de cargar la página. Comprobar `WebViewFeature.WEB_MESSAGE_LISTENER`; si falta, la página se arregla sola con su video mudo. No usar `addJavascriptInterface`.
- **Pantalla encendida:** `FLAG_KEEP_SCREEN_ON`.
- **Navegación:** solo dentro del origen del servidor. El enlace a HD Soluciones no se abre en la app.
- **http en la red local:** desde Android 9 está bloqueado por defecto, y la configuración de red admite direcciones puntuales, no rangos. Como la dirección la escribe el usuario, hay que habilitarlo para toda la app, o usar solo la dirección https.
- **Manifiesto:** `LEANBACK_LAUNCHER`, `android.software.leanback`, `android.hardware.touchscreen` con `required="false"` y un banner de 320 × 180 px con el nombre del juego.

## Compilar e instalar
Es un proyecto de Gradle aparte, en `android-tv/`: ni el servidor ni Docker lo necesitan. Hacen falta el JDK 21 y el SDK de Android con la plataforma 35.

```bash
ANDROID_HOME=~/Library/Android/sdk ./gradlew -p android-tv assembleRelease
# queda en android-tv/app/build/outputs/apk/release/app-release.apk
adb connect <IP de la TV>:5555 && adb install -r android-tv/app/build/outputs/apk/release/app-release.apk
```

- Se instala directo, sin Google Play. Sirve desde Android 6 (`minSdk 23`), en Android TV, Google TV y Fire TV.
- La dirección que aparece escrita la primera vez es `https://seiscostas.aplicativos.com.ar`. Para compilar con otra: `-Pservidor=http://192.168.0.10:8090`.
- **Firma:** `android-tv/firma.jks` y `android-tv/firma.properties` no van al repositorio. Hay que guardar una copia: sin ellos, para actualizar la app hay que desinstalarla antes. Sin esos archivos la compilación sale sin firmar y no se puede instalar.
- Al publicar una versión nueva, subir `versionCode` en `android-tv/app/build.gradle.kts` y copiar el archivo firmado a `web-client/seis-costas-tv.apk`.
- **Descarga:** el menú y el emparejamiento de `/tv` llevan con un enlace a `/app`, que tiene el archivo y el tutorial de instalación (`web-client/app.js`). Se muestra solo en un navegador: dentro de la app existe `window.SeisCostasApp` y no aparece.
- El ícono y el banner salen de `web-client/faros.jpg`.

Fuentes consultadas el 2026-12-30 en developer.android.com: puente de WebView, primeros pasos y lista de publicación de TV, configuración de seguridad de red y pantalla encendida.
