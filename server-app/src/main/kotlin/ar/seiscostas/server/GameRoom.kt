package ar.seiscostas.server

import ar.seiscostas.ai.HeuristicBot
import ar.seiscostas.ai.Profile
import ar.seiscostas.engine.*
import ar.seiscostas.persistence.GameStore
import ar.seiscostas.persistence.SaveFile
import ar.seiscostas.persistence.Seat
import ar.seiscostas.protocol.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import java.time.Instant

/** Extremo de una conexión. [seat] nulo es la TV. */
class Client(val seat: PlayerId?) {
    val out = Channel<ServerMessage>(64)
    @Volatile var closeCode: Short = 1000; private set
    @Volatile var closeReason: String = ""; private set

    fun send(m: ServerMessage) { if (out.trySend(m).isFailure) kick(4408, "SLOW_CLIENT") }
    fun kick(code: Short, reason: String) {
        if (closeCode == 1000.toShort()) { closeCode = code; closeReason = reason }
        out.close()
    }
}

/**
 * Una partida. Todo cambio pasa por [change]: aplicar, guardar y recién entonces difundir.
 */
class GameRoom(save: SaveFile, private val store: GameStore, private val cfg: Config, private val clock: () -> Long) {
    private class SeatState(var info: Seat, val bot: HeuristicBot) {
        var client: Client? = null
        var takeover = false
        var disconnectedAt = 0L
        val vacant get() = !info.isBot && info.tokenHash == null
        val byBot get() = info.isBot || takeover
        val byPhone get() = client != null && !byBot
    }

    private val log = LoggerFactory.getLogger("Partida")
    private val lock = Mutex()
    val gameId = save.gameId
    val joinCode = save.joinCode
    @Volatile private var state = save.state
    private var rev = save.rev
    private var started = save.started
    private var closed = false // se abrió otra partida: esta ya no cambia ni se guarda
    private var paused = save.started && save.state.phase != Phase.GAME_OVER // tras reiniciar vuelve en pausa
    private val seats = save.seats.map { SeatState(it, HeuristicBot(Profile.entries[it.id % Profile.entries.size])) }
    private val tvs = mutableSetOf<Client>()
    /** X14: sin ningún celular jugando, los bots esperan. */
    private val waiting get() = seats.none { it.byPhone }
    private var discardUntil: Long? = null
    private var offerSince = emptyMap<Int, Long>()
    private var nextBotAt = 0L
    private val answered = HashMap<Pair<PlayerId?, String>, ServerMessage>()
    private val answeredOrder = ArrayDeque<Pair<PlayerId?, String>>()

    /** De a uno por vez y sin cortarse por la mitad si se cae la conexión que lo pidió. */
    private suspend fun <T> change(block: suspend () -> T): T = withContext(NonCancellable) { lock.withLock { block() } }

    // --- Entrada y conexión

    class Joined(val seat: PlayerId, val token: String)

    /** null si la partida empezó, está llena o se cerró. */
    suspend fun join(name: String): Joined? = change {
        val s = seats.firstOrNull { it.vacant }?.takeIf { !started && !closed } ?: return@change null
        val token = Secrets.token()
        val old = s.info
        s.info = old.copy(name = name, tokenHash = Secrets.hash(token))
        try { persist() } catch (e: Exception) { s.info = old; throw e }
        s.disconnectedAt = clock()
        broadcast()
        Joined(old.id, token)
    }

    suspend fun seatFor(token: String): PlayerId? = lock.withLock {
        val h = Secrets.hash(token)
        seats.firstOrNull { it.info.tokenHash?.let { t -> Secrets.same(t, h) } == true }?.info?.id
    }

    suspend fun attach(c: Client) = lock.withLock {
        if (closed) return@withLock c.kick(4404, "GAME_NOT_ACTIVE")
        if (c.seat == null) tvs += c
        else seats[c.seat].let { s ->
            val waited = waiting
            s.client?.kick(4409, "REPLACED")
            s.client = c
            s.takeover = false
            if (waited && started && !paused) resume() // los plazos empiezan de nuevo
        }
        broadcast()
    }

    suspend fun detach(c: Client) = lock.withLock {
        if (c.seat == null) tvs -= c
        else seats[c.seat].let { s ->
            if (s.client !== c) return@withLock // ya la reemplazó otra
            s.client = null
            s.disconnectedAt = clock()
        }
        broadcast()
    }

    suspend fun close() = lock.withLock {
        closed = true
        (tvs + seats.mapNotNull { it.client }).forEach { it.kick(4404, "GAME_NOT_ACTIVE") }
    }

    /** Hay una TV o un celular conectado ahora. */
    suspend fun live() = lock.withLock { !closed && !over && (tvs.isNotEmpty() || seats.any { it.client != null }) }

    val over get() = state.phase == Phase.GAME_OVER

    /** X13: termina sin ganador. Si todavía estaba en la sala de espera, además se cierra. */
    suspend fun finish() {
        change {
            if (closed || over) return@change
            val ended = GameEngine.end(state)
            persist(ended)
            state = ended; paused = false; discardUntil = null; offerSince = emptyMap()
            broadcast()
        }
        if (!started) close()
    }

    // --- Comandos

    suspend fun handle(c: Client, cmd: Command) = change {
        if (closed) return@change
        val key = c.seat to cmd.cmdId
        answered[key]?.let { c.send(it); return@change }
        if (c.seat != null && seats[c.seat].client !== c) return@change
        val refusal = try {
            when (val a = cmd.action) {
                is PlayerAction -> when {
                    c.seat == null -> EngineResult.Rejected("PLAYERS_ONLY")
                    !started -> EngineResult.Rejected("NOT_STARTED")
                    paused -> EngineResult.Rejected("PAUSED")
                    seats[c.seat].takeover -> EngineResult.Rejected("SEAT_TAKEN_BY_BOT")
                    else -> play(c.seat, a)
                }
                is TableAction -> if (c.seat != null) EngineResult.Rejected("TV_ONLY") else table(a)
            }
        } catch (e: java.io.IOException) {
            log.error("No se pudo guardar; la acción no se aplicó", e)
            EngineResult.Rejected("STORAGE_ERROR")
        }
        if (refusal == null) rev++
        val answer = if (refusal == null) Ack(gameId = gameId, cmdId = cmd.cmdId, rev = rev)
        else Reject(gameId = gameId, cmdId = cmd.cmdId, code = refusal.code, ruleId = refusal.ruleId)
        answered[key] = answer
        answeredOrder += key
        if (answeredOrder.size > 500) answered -= answeredOrder.removeFirst()
        c.send(answer)
        if (refusal == null) broadcast(bump = false)
    }

    private suspend fun play(p: PlayerId, a: PlayerAction): EngineResult.Rejected? =
        when (val r = GameEngine.apply(state, p, a)) {
            is EngineResult.Rejected -> r
            is EngineResult.Ok -> {
                persist(r.state)
                val now = clock()
                if (r.state.phase != Phase.DISCARD) discardUntil = null
                else if (state.phase != Phase.DISCARD) discardUntil = now + cfg.discardMs
                offerSince = r.state.offers.associate { it.id to (offerSince[it.id] ?: now) }
                state = r.state
                nextBotAt = now + cfg.botDelayMs
                null
            }
        }

    private suspend fun table(a: TableAction): EngineResult.Rejected? {
        when (a) {
            is AddBot -> {
                val s = seats.getOrNull(a.seat) ?: return EngineResult.Rejected("BAD_ID")
                if (started) return EngineResult.Rejected("ALREADY_STARTED")
                if (!s.vacant) return EngineResult.Rejected("SEAT_TAKEN")
                if (seats.all { it === s || it.info.isBot }) return PHONE_REQUIRED
                val old = s.info
                s.info = old.copy(name = BOT_NAMES[a.seat], isBot = true)
                try { persist() } catch (e: Exception) { s.info = old; throw e }
            }
            StartGame -> {
                if (started) return EngineResult.Rejected("ALREADY_STARTED")
                if (seats.any { it.vacant }) return EngineResult.Rejected("SEATS_EMPTY")
                if (waiting) return PHONE_REQUIRED
                val named = state.copy(players = state.players.map { it.copy(name = seats[it.id].info.name) })
                persist(named, true)
                state = named; started = true; resume()
            }
            Pause -> { if (!started) return EngineResult.Rejected("NOT_STARTED"); paused = true }
            Resume -> { if (!started) return EngineResult.Rejected("NOT_STARTED"); resume() }
            is SeatToBot -> {
                val s = seats.getOrNull(a.seat) ?: return EngineResult.Rejected("BAD_ID")
                if (s.vacant) return EngineResult.Rejected("SEAT_EMPTY")
                if (seats.none { it !== s && it.byPhone }) return PHONE_REQUIRED
                s.takeover = true
            }
            Rematch -> {
                if (!started || !over) return EngineResult.Rejected("WRONG_PHASE")
                if (waiting) return PHONE_REQUIRED
                val fresh = GameEngine.newGame(seats.map { it.info.name }, Secrets.seed())
                persist(fresh)
                state = fresh; discardUntil = null; resume()
            }
        }
        return null
    }

    private fun resume() {
        val now = clock()
        paused = false
        seats.forEach { it.disconnectedAt = now }
        if (state.phase == Phase.DISCARD) discardUntil = now + cfg.discardMs
        offerSince = state.offers.associate { it.id to now }
        nextBotAt = now + cfg.botDelayMs
    }

    private suspend fun persist(s: GameState = state, isStarted: Boolean = started) {
        val file = SaveFile(
            gameId = gameId, rev = rev + 1, savedAt = Instant.ofEpochMilli(clock()).toString(),
            seats = seats.map { it.info }, state = s, joinCode = joinCode, started = isStarted,
        )
        withContext(Dispatchers.IO) { store.save(file) }
    }

    // --- Plazos y bots

    suspend fun tick() = change {
        if (closed || !started || paused || state.phase == Phase.GAME_OVER) return@change
        val now = clock()
        if (tvs.isEmpty() && seats.all { it.client == null }) { paused = true; return@change }
        if (waiting) return@change
        var changed = false
        for (s in seats) if (!s.byBot && s.client == null && now - s.disconnectedAt >= cfg.disconnectMs) {
            s.takeover = true; changed = true
        }
        if (discardUntil?.let { now >= it } == true) {
            for (p in state.pendingDiscards.keys.toList()) changed = botPlays(p, false) || changed
        } else if (now >= nextBotAt) {
            for (i in 1..seats.size) {
                val p = (state.active + i) % seats.size
                val waited = state.offers.any { it.from == p && now - (offerSince[it.id] ?: now) >= cfg.offerMs }
                if (seats[p].byBot && botPlays(p, waited)) { changed = true; break }
            }
        }
        if (changed) broadcast()
    }

    private suspend fun botPlays(p: PlayerId, waited: Boolean): Boolean {
        val a = seats[p].bot.choose(state.toPrivatePlayerState(p), waited) ?: return false
        val r = play(p, a) ?: return true
        log.error("El bot {} eligió una acción inválida: {} → {}", p, a, r.code)
        nextBotAt = clock() + 5_000
        return false
    }

    // --- Vistas

    private fun broadcast(bump: Boolean = true) {
        if (bump) rev++
        val info = SessionInfo(
            connected = seats.filter { it.client != null }.map { it.info.id }.toSet(),
            bots = seats.filter { it.byBot }.map { it.info.id }.toSet(),
            paused = paused, remainingMs = if (paused || waiting) null else discardUntil?.let { maxOf(0, it - clock()) },
        )
        fun PublicTvState.withSession() = copy(
            rev = this@GameRoom.rev, phase = if (started) phase else Phase.LOBBY,
            players = players.map { it.copy(name = seats[it.id].info.name) },
        )
        val tv = StateMessage(gameId = gameId, rev = rev, view = state.toPublicTvState(info).withSession())
        tvs.toList().forEach { it.send(tv) }
        for (s in seats) {
            val c = s.client ?: continue
            val v = state.toPrivatePlayerState(s.info.id, info)
            val legal = if (started && !paused && !s.takeover) v.legal else LegalActions()
            c.send(StateMessage(gameId = gameId, rev = rev, view = v.copy(publicState = v.publicState.withSession(), legal = legal)))
        }
    }

    private companion object {
        val BOT_NAMES = listOf("Brisa", "Marea", "Ancla", "Boya")
        val PHONE_REQUIRED = EngineResult.Rejected("PHONE_REQUIRED", "X14")
    }
}
