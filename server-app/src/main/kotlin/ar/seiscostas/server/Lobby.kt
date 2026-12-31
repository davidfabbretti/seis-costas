package ar.seiscostas.server

import ar.seiscostas.engine.GameEngine
import ar.seiscostas.persistence.*
import ar.seiscostas.protocol.Phase
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import org.slf4j.LoggerFactory
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class SavedGame(val gameId: String, val savedAt: String, val names: List<String>, val finished: Boolean, val live: Boolean = false, val joinCode: String = "")

/** Administra las salas activas. Cada una es independiente de las demás. */
class Lobby(private val store: GameStore, private val cfg: Config, private val record: (MatchResult) -> Unit, private val clock: () -> Long) {
    private val log = LoggerFactory.getLogger("Lobby")
    private val lock = Mutex()
    /** Por gameId. Se agregan y se quitan solo con [lock] tomado. */
    private val rooms = ConcurrentHashMap<String, GameRoom>()

    fun room(id: String): GameRoom? = rooms[id]

    /** Se comparan todas, para no revelar nada por el tiempo de respuesta. */
    fun byCode(code: String): GameRoom? = rooms.values.filter { it.joinCode.isNotEmpty() && Secrets.same(code, it.joinCode) }.firstOrNull()

    /** Las terminadas no cambian más, salvo las de salas activas, que admiten otra partida: se leen una sola vez, porque las TV consultan la lista seguido. */
    private val ended = ConcurrentHashMap<String, SavedGame>()

    fun saved(): List<SavedGame> = store.list().mapNotNull { id ->
        val current = rooms.containsKey(id) // antes de leer: si cambia en el medio, no queda anotado un dato viejo
        try {
            ended[id]?.takeIf { !current } ?: store.load(id)?.let { s -> SavedGame(id, s.savedAt, s.seats.map { it.name }, s.over, joinCode = s.joinCode) }?.also { if (it.finished && !current) ended[id] = it }
        } catch (e: Exception) { log.warn("No se puede leer la partida {}: {}", id, e.message); null }
    }

    /** Las guardadas; `live` marca las que tienen alguna pantalla conectada. */
    suspend fun list(): List<SavedGame> {
        val now = rooms.values.filter { it.live() }.map { it.gameId }.toSet()
        return saved().map { if (it.gameId in now) it.copy(live = true) else it }
    }

    /** Al arrancar vuelven, en pausa, todas las partidas sin terminar. */
    suspend fun restore() {
        lock.withLock { settleSaved() }
        for (g in saved()) if (!g.finished) try { open(g.gameId) } catch (e: CancellationException) { throw e } catch (e: Exception) {
            log.warn("No se pudo abrir la partida {}: {}", g.gameId, e.message)
        }
    }

    /** Puede haber resultados pendientes en partidas que ya no están abiertas. */
    @Volatile private var owed = false
    private var nextSettleAt = 0L

    /** Pasa a la base los resultados pendientes, de las salas activas y de las guardadas. */
    suspend fun settle() {
        rooms.values.forEach { it.settle() }
        if (owed && clock() >= nextSettleAt) withContext(Dispatchers.IO) { lock.withLock { settleSaved() } }
    }

    /** Con [lock] tomado, para que nadie abra una de estas partidas mientras se reescribe. */
    private fun settleSaved() {
        nextSettleAt = clock() + RETRY_MS
        owed = false
        for (id in store.list()) if (!rooms.containsKey(id)) try {
            val save = store.load(id)?.takeIf { it.pending.isNotEmpty() } ?: continue
            save.pending.forEach(record)
            store.save(save.copy(rev = save.rev + 1, pending = emptyList())) // savedAt no cambia: ver end()
        } catch (e: Exception) { owed = true; log.warn("Quedan resultados pendientes en la partida {}: {}", id, e.message) }
    }

    /** Crea una sala nueva sin tocar las demás. */
    suspend fun create(): GameRoom = lock.withLock {
        val code = generateSequence { Secrets.code(6) }.first { c -> rooms.values.none { it.joinCode == c } }
        val save = SaveFile(
            gameId = "g" + Secrets.code(10), rev = 0, savedAt = Instant.ofEpochMilli(clock()).toString(),
            seats = List(4) { Seat(it, "", false) }, joinCode = code, started = false,
            state = GameEngine.newGame(List(4) { "" }, Secrets.seed()),
        )
        store.save(save)
        add(save)
    }

    suspend fun open(id: String): GameRoom? = lock.withLock {
        val room = rooms[id]
        if (room != null) room.takeIf { !it.over } else store.load(id)?.takeIf { !it.over }?.let { add(it) }
    }

    /** X13: termina sin ganador una partida activa o guardada. false si no existe. */
    suspend fun end(id: String): Boolean = lock.withLock {
        rooms[id]?.let { it.finish(); return@withLock true }
        val save = store.load(id) ?: return@withLock false
        // savedAt no cambia: dice cuándo se jugó por última vez.
        if (!save.over) store.save(save.copy(rev = save.rev + 1, state = GameEngine.end(save.state)))
        true
    }

    private val SaveFile.over get() = state.phase == Phase.GAME_OVER

    /** Con [lock] tomado. De paso libera las salas terminadas donde ya no queda nadie. */
    private suspend fun add(save: SaveFile): GameRoom {
        for (r in rooms.values) if (r.retire()) { rooms -= r.gameId; if (r.owes) owed = true }
        return GameRoom(save, store, cfg, record, clock).also { rooms[it.gameId] = it }
    }

    suspend fun run(): Unit = coroutineScope {
        launch {
            while (true) {
                delay(1_000)
                try { settle() } catch (e: CancellationException) { throw e } catch (e: Exception) { log.error("No se pudieron guardar los resultados", e) }
            }
        }
        while (true) {
            delay(TICK_MS.coerceAtMost(cfg.botDelayMs.coerceAtLeast(1)))
            // A la vez, y el error de una no frena a las otras.
            coroutineScope {
                for (r in rooms.values) launch {
                    try { r.tick() } catch (e: CancellationException) { throw e } catch (e: Exception) { log.error("Falló un ciclo de la partida {}", r.gameId, e) }
                }
            }
        }
    }

    private companion object { const val TICK_MS = 200L }
}
