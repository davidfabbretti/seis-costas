package ar.seiscostas.server

import ar.seiscostas.engine.GameEngine
import ar.seiscostas.persistence.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import org.slf4j.LoggerFactory
import java.time.Instant

@Serializable
data class SavedGame(val gameId: String, val savedAt: String, val names: List<String>, val finished: Boolean)

/** Administra la única partida activa. */
class Lobby(private val store: GameStore, private val cfg: Config, private val clock: () -> Long) {
    private val log = LoggerFactory.getLogger("Lobby")
    private val lock = Mutex()
    @Volatile var room: GameRoom? = null; private set

    fun saved(): List<SavedGame> = store.list().mapNotNull { id ->
        try {
            store.load(id)?.let { s -> SavedGame(id, s.savedAt, s.seats.map { it.name }, s.state.winner != null) }
        } catch (e: Exception) { log.warn("No se puede leer la partida {}: {}", id, e.message); null }
    }

    /** Al arrancar vuelve, en pausa, a la última partida sin terminar. */
    suspend fun restore() { saved().maxByOrNull { it.savedAt }?.takeIf { !it.finished }?.let { open(it.gameId) } }

    suspend fun create(): GameRoom = lock.withLock {
        val save = SaveFile(
            gameId = "g" + Secrets.code(10), rev = 0, savedAt = Instant.ofEpochMilli(clock()).toString(),
            seats = List(4) { Seat(it, "", false) }, joinCode = Secrets.code(6), started = false,
            state = GameEngine.newGame(List(4) { "" }, Secrets.seed()),
        )
        store.save(save)
        swap(save)
    }

    suspend fun open(id: String): GameRoom? = lock.withLock {
        room?.takeIf { it.gameId == id } ?: store.load(id)?.let { swap(it) }
    }

    private suspend fun swap(save: SaveFile): GameRoom {
        room?.close()
        return GameRoom(save, store, cfg, clock).also { room = it }
    }

    suspend fun run() {
        while (true) {
            delay(TICK_MS.coerceAtMost(cfg.botDelayMs.coerceAtLeast(1)))
            try { room?.tick() } catch (e: CancellationException) { throw e } catch (e: Exception) { log.error("Falló un ciclo de la partida", e) }
        }
    }

    private companion object { const val TICK_MS = 200L }
}
