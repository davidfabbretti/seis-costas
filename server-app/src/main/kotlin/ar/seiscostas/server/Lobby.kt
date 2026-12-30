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
data class SavedGame(val gameId: String, val savedAt: String, val names: List<String>, val finished: Boolean, val live: Boolean = false)

/** Hay otra partida abierta en alguna pantalla y no se pidió reemplazarla. */
class GameLive : Exception()

/** Administra la única partida activa. */
class Lobby(private val store: GameStore, private val cfg: Config, private val record: (MatchResult) -> Unit, private val clock: () -> Long) {
    private val log = LoggerFactory.getLogger("Lobby")
    private val lock = Mutex()
    @Volatile var room: GameRoom? = null; private set

    /** Las terminadas no cambian más, salvo la que está en la sala, que admite otra partida: se leen una sola vez, porque las TV consultan la lista seguido. */
    private val ended = ConcurrentHashMap<String, SavedGame>()

    fun saved(): List<SavedGame> = store.list().mapNotNull { id ->
        val current = id == room?.gameId // antes de leer: si cambia en el medio, no queda anotado un dato viejo
        try {
            ended[id]?.takeIf { !current } ?: store.load(id)?.let { s -> SavedGame(id, s.savedAt, s.seats.map { it.name }, s.over) }?.also { if (it.finished && !current) ended[id] = it }
        } catch (e: Exception) { log.warn("No se puede leer la partida {}: {}", id, e.message); null }
    }

    /** Las guardadas; `live` marca la que está abierta en alguna pantalla. */
    suspend fun list(): List<SavedGame> {
        val now = room?.takeIf { it.live() }?.gameId
        return saved().map { if (it.gameId == now) it.copy(live = true) else it }
    }

    /** Al arrancar vuelve, en pausa, a la última partida sin terminar. */
    suspend fun restore() {
        lock.withLock { settleSaved() }
        saved().maxByOrNull { it.savedAt }?.takeIf { !it.finished }?.let { open(it.gameId, true) }
    }

    /** Puede haber resultados pendientes en partidas que ya no están abiertas. */
    @Volatile private var owed = false
    private var nextSettleAt = 0L

    /** Pasa a la base los resultados pendientes, de la partida abierta y de las guardadas. */
    suspend fun settle() {
        room?.settle()
        if (owed && clock() >= nextSettleAt) withContext(Dispatchers.IO) { lock.withLock { settleSaved() } }
    }

    /** Con [lock] tomado, para que nadie abra una de estas partidas mientras se reescribe. */
    private fun settleSaved() {
        nextSettleAt = clock() + RETRY_MS
        owed = false
        for (id in store.list()) if (id != room?.gameId) try {
            val save = store.load(id)?.takeIf { it.pending.isNotEmpty() } ?: continue
            save.pending.forEach(record)
            store.save(save.copy(rev = save.rev + 1, pending = emptyList())) // savedAt no cambia: ver end()
        } catch (e: Exception) { owed = true; log.warn("Quedan resultados pendientes en la partida {}: {}", id, e.message) }
    }

    /** Si hay una partida abierta en alguna pantalla, solo la cierra con [replace]. */
    suspend fun create(replace: Boolean): GameRoom = lock.withLock {
        guard(replace)
        val save = SaveFile(
            gameId = "g" + Secrets.code(10), rev = 0, savedAt = Instant.ofEpochMilli(clock()).toString(),
            seats = List(4) { Seat(it, "", false) }, joinCode = Secrets.code(6), started = false,
            state = GameEngine.newGame(List(4) { "" }, Secrets.seed()),
        )
        store.save(save)
        swap(save)
    }

    suspend fun open(id: String, replace: Boolean): GameRoom? = lock.withLock {
        room?.takeIf { it.gameId == id && !it.over } ?: store.load(id)?.takeIf { !it.over }?.let { guard(replace); swap(it) }
    }

    /** X13: termina sin ganador la partida activa o una guardada. false si no existe. */
    suspend fun end(id: String): Boolean = lock.withLock {
        room?.takeIf { it.gameId == id }?.let { it.finish(); return@withLock true }
        val save = store.load(id) ?: return@withLock false
        // savedAt no cambia: restore() lo usa para saber cuál fue la última partida jugada.
        if (!save.over) store.save(save.copy(rev = save.rev + 1, state = GameEngine.end(save.state)))
        true
    }

    private val SaveFile.over get() = state.phase == Phase.GAME_OVER

    private suspend fun guard(replace: Boolean) { if (!replace && room?.live() == true) throw GameLive() }

    private suspend fun swap(save: SaveFile): GameRoom {
        room?.let { it.close(); if (it.owes) owed = true }
        return GameRoom(save, store, cfg, record, clock).also { room = it }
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
            try { room?.tick() } catch (e: CancellationException) { throw e } catch (e: Exception) { log.error("Falló un ciclo de la partida", e) }
        }
    }

    private companion object { const val TICK_MS = 200L }
}
