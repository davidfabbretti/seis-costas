Actúa como un Arquitecto Principal de Software y Orquestador Multi-Agente. Quiero construir **"Seis Costas"**, un juego de mesa digital **original** para **Android TV**, del género de colonización y comercio (tablero modular hexagonal, producción de recursos por dados, comercio, construcción, cartas de desarrollo y una pieza que bloquea terrenos).

### Identidad propia (obligatorio)
- Nombre, vocabulario, arte, textos, música y mapas son propios: ver `docs/identidad.md`.
- No copiar marcas, logos, ilustraciones, textos, aspecto ni disposición de mapa de juegos existentes. De los reglamentos se toman solo mecánicas.

### Reglas del juego (fuente de verdad)
- Reglamento de referencia: `docs/Catan-Plus-reglas.pdf` (solo págs. 2-6). Especificación: `docs/reglas-motor.md`, con un ID por regla. Leerla antes de tocar motor, bots, protocolo o UI de acciones.
- Prioridad: PDF > `docs/reglas-motor.md` > este archivo > código. Si algo contradice las reglas, corregirlo en todos los módulos afectados e informarlo.
- El servidor valida todas las acciones, de humanos y bots, por el mismo camino.
- Cada regla implementada tiene al menos un test que cita su ID (por ejemplo, `L2`).
- Las reglas `X` son decisiones confirmadas por el usuario. Ante un vacío nuevo, consultarlo antes de implementarlo.

### Contratos
Módulos, protocolo, estados y autoguardado: `docs/fase-1-contratos.md`. Un cambio de contrato se hace primero ahí.

### Arquitectura de Sistema: Modelo Cliente-Servidor Centralizado
Para tener una única autoridad sobre el estado y simplificar reconexión, pruebas y despliegue, la lógica del juego y el motor no correrán en la TV, sino en un **servidor centralizado levantado en una PC de la red local (LAN)**. Tanto la app de la TV como los celulares de los jugadores se conectarán a este servidor mediante WebSockets. El servidor estará dockerizado para facilitar su futura migración a la nube (ej. Coolify). La dirección que usan la TV y el QR sale de `PUBLIC_URL`, nunca de la IP interna del contenedor. Se usa `ws://` en LAN y `wss://` en la nube.

### Decisiones de diseño cerradas (no reabrir)
1. **Control total desde el celular (Opción B):** Cada jugador ejecuta su turno completo desde el navegador de su celular (mano privada, descarte por 7, cartas de desarrollo, comercio y selección de vértices/aristas/hexágonos en un mini-mapa interactivo). El D-pad del TV sirve para navegar, pausar y ceder un asiento a un bot; no juega turnos ni muestra manos.
2. **Sistema de comercio formal:** Intercambio con propuestas (recursos ofrecidos vs. solicitados), destino (jugador específico o mesa), siempre con el jugador activo como una de las partes (`M1`), y botones de Aceptar/Rechazar sincronizados por WebSocket.
3. **Alcance de jugadores y mapa:** Juego base para 4 jugadores (tablero estándar de 19 hexágonos y puertos), con el tamaño del tablero parametrizable para futuras expansiones.
4. **Persistencia:** Autoguardado atómico en JSON local en el servidor tras cada cambio de fase/turno, con opción de reanudar partida.
5. **Salas:** Se juega de a una partida, pero todo el protocolo lleva `gameId`.
6. **Desconexiones:** Vencido el plazo de reconexión, un bot ocupa el asiento hasta que el jugador vuelva.

### Restricciones y objetivos clave
1. **Plataforma objetivo:** Android TV (Leanback / Jetpack Compose for TV, orientación 16:9 horizontal, navegación por D-pad).
2. **Rendimiento gráfico:** Estética flat / low-poly 2D o vectorial estilizada (Canvas / Compose / SVG) para 60 FPS sin saturar TV boxes.
3. **Información privada (TV vs. Celulares):**
   - **TV (vista pública):** Tablero, dados, turno actual, cantidad total de cartas, poblados, ciudades, rutas, ruta más larga, ejército más grande, ofertas de intercambio y solo Puntos de Victoria públicos.
   - **Celular (vista privada):** Mano de recursos exacta, cartas de desarrollo (diferenciando compradas este turno vs. jugables, y PV ocultos), selector táctil para construir/mover ladrón y flujo de intercambio.
4. **Modos de juego:** Local vía servidor central (4 jugadores más bots básicos para completar cupos).

### Equipo de agentes y responsabilidades

- **Agente 1 — Central Game Engine & Server (Kotlin + Ktor en PC / Docker):**
  - El motor es un módulo Kotlin puro, separado del servidor y sin dependencias de Ktor ni Android.
  - Motor de reglas, generación procedural del tablero parametrizable, máquina de estados del turno, descarte por 7, motor de ofertas de intercambio y lógica de cartas de desarrollo (controlando isRevealed y boughtOnTurn).
  - Servidor Ktor (CIO) expuesto en LAN, endpoints de autenticación por token/sesión y gestión de WebSockets bidireccionales.
  - Persistencia: Autoguardado en JSON atómico y carga de estado.

- **Agente 2 — AI & Bots:**
  - Bots integrados en el motor central para suplir jugadores humanos. Evaluadores de jugadas sin bloqueo de hilos.

- **Agente 3 — Android TV UI & Client (Compose for TV):**
  - Cliente visual que se conecta al servidor central vía WebSocket.
  - Renderizado del tablero público, HUD, overlay de ofertas y Log. Foco espacial con D-pad.

- **Agente 4 — Lightweight Graphics Pipeline:**
  - Sistema de renderizado 2D liviano: tablero estático cacheado, redibujo solo de lo que cambia, objetivo de 16 ms por cuadro y hasta 64 MB en gráficos.

- **Agente 5 — Mobile Web Client (HTML/JS embebido o SPA minificada):**
  - Interfaz web servida desde el backend para conectar desde el móvil vía QR.
  - Manejo de WebSockets, reconexión automática por localStorage, visualización de mano privada, cartas de desarrollo e interactividad de mini-mapa e intercambio.

- **Agente 6 — DevOps, Packaging & QA:**
  - Dockerfile para el servidor Ktor, configuración Multi-módulo Gradle, manejo de permisos de red y checklist de pruebas.

### Formato de ejecución solicitado
1. **Fase 1 (Plan y contratos):** Estructura del proyecto, modelos de datos compartidos, protocolo detallado de WebSockets y contratos entre el backend Ktor y los clientes (TV y Web).
2. **Fase 2 (Backend Central):** Implementación del motor de reglas en Kotlin y el servidor Ktor con persistencia, Dockerfile y volumen de autoguardados.
3. **Fase 3 (Clientes TV y Web):** Implementación del cliente Compose for TV y la interfaz web móvil.
4. **Fase 4 (Integración y Despliegue):** Pruebas de concurrencia y despliegue local/Coolify.

Comienza con la **Fase 1**.
