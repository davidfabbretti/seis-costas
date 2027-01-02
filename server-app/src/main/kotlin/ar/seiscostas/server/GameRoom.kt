package ar.seiscostas.server

import ar.seiscostas.ai.HeuristicBot
import ar.seiscostas.ai.Profile
import ar.seiscostas.engine.*
import ar.seiscostas.persistence.*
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

/** Cada cuánto se reintenta pasar un resultado a la base de perfiles. */
internal const val RETRY_MS = 30_000L

/** Ese perfil ya ocupa un asiento de la partida. */
class NameSeated : Exception()

/**
 * Una partida. Todo cambio pasa por [change]: aplicar, guardar y recién entonces difundir.
 * [record] pasa un resultado a la base de perfiles; si falla, queda pendiente en el guardado y se reintenta.
 */
class GameRoom(
    save: SaveFile, private val store: GameStore, private val cfg: Config,
    private val record: (MatchResult) -> Unit, private val clock: () -> Long,
) {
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
    private var matchId = save.matchId ?: if (save.started) Secrets.code(20) else null
    @Volatile private var pending = save.pending
    @Volatile private var nextFlushAt = 0L
    private var closed = false // la sala se cerró: ya no cambia ni se guarda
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
    /** Solo en memoria: no va al guardado. */
    private val chat = ArrayDeque<ChatLine>()
    private var chatCount = 0
    private val spokeAt = HashMap<PlayerId, ArrayDeque<Long>>()

    /** De a uno por vez y sin cortarse por la mitad si se cae la conexión que lo pidió. */
    private suspend fun <T> change(block: suspend () -> T): T = withContext(NonCancellable) { lock.withLock { block() } }

    // --- Entrada y conexión

    class Joined(val seat: PlayerId, val token: String)

    /** null si la partida empezó, está llena o se cerró. Sin [profileId] entra como invitado. */
    suspend fun join(name: String, profileId: String? = null): Joined? = change {
        val s = seats.firstOrNull { it.vacant }?.takeIf { !started && !closed } ?: return@change null
        if (profileId != null && seated(profileId)) throw NameSeated()
        val token = Secrets.token()
        val old = s.info
        s.info = old.copy(name = name, tokenHash = Secrets.hash(token), profileId = profileId)
        try { persist() } catch (e: Exception) { s.info = old; throw e }
        s.disconnectedAt = clock()
        broadcast()
        Joined(old.id, token)
    }

    private fun seated(profileId: String) = seats.any { it.info.profileId == profileId }
    suspend fun hasProfile(profileId: String) = lock.withLock { seated(profileId) }
    suspend fun hasRoom() = lock.withLock { !started && !closed && seats.any { it.vacant } }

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

    /** La cierra si terminó y no queda nadie conectado que pueda pedir otra partida. Falso si sigue en uso. */
    suspend fun retire(): Boolean = lock.withLock {
        if (over && tvs.isEmpty() && seats.all { it.client == null }) closed = true
        closed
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
                    else -> play(c.seat, a, byBot = false)
                }
                is Chat -> if (c.seat == null) EngineResult.Rejected("PLAYERS_ONLY") else say(c.seat, a.text)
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

    private fun say(p: PlayerId, raw: String): EngineResult.Rejected? {
        // Sin saltos de línea ni marcas que den vuelta el texto de los demás.
        val text = raw.filter { !it.isISOControl() && it !in '\u202A'..'\u202E' && it !in '\u2066'..'\u2069' }.trim()
        if (text.length > CHAT_LENGTH || text.none { !it.isWhitespace() && it.category != CharCategory.FORMAT }) return EngineResult.Rejected("BAD_TEXT")
        val now = clock(); val times = spokeAt.getOrPut(p) { ArrayDeque() }
        while (times.isNotEmpty() && now - times.first() >= CHAT_WINDOW_MS) times.removeFirst()
        if (times.size >= CHAT_BURST) return EngineResult.Rejected("CHAT_TOO_FAST")
        times += now
        chat += ChatLine(++chatCount, p, text)
        if (chat.size > CHAT_KEPT) chat.removeFirst()
        return null
    }

    private suspend fun play(p: PlayerId, a: PlayerAction, byBot: Boolean): EngineResult.Rejected? =
        when (val r = GameEngine.apply(state, p, a)) {
            is EngineResult.Rejected -> r
            is EngineResult.Ok -> {
                val infos = afterTurn(r.state, byBot)
                val due = pending + listOfNotNull(resultOf(r.state, infos))
                persist(r.state, infos = infos, due = due)
                infos.forEach { seats[it.id].info = it }; pending = due
                val now = clock()
                if (r.state.phase != Phase.DISCARD) discardUntil = null
                else if (state.phase != Phase.DISCARD) discardUntil = now + cfg.discardMs
                offerSince = r.state.offers.associate { it.id to (offerSince[it.id] ?: now) }
                state = r.state
                nextBotAt = now + cfg.botDelayMs
                null
            }
        }

    /** Los asientos con el turno contado, si [next] lo terminó: pasó al siguiente o alguien ganó. */
    private fun afterTurn(next: GameState, byBot: Boolean): List<Seat> {
        val ended = state.turn > 0 && (next.turn > state.turn || next.winner != null)
        return seats.map { it.info }.map { if (ended && it.id == state.active) it.copy(turns = it.turns + 1, botTurns = it.botTurns + if (byBot) 1 else 0) else it }
    }

    /** null si no hay ganador (X13) o nadie en la mesa tiene perfil. */
    private fun resultOf(end: GameState, infos: List<Seat>): MatchResult? {
        val id = matchId
        if (id == null || end.winner == null || infos.all { it.profileId == null }) return null
        return MatchResult(id, Instant.ofEpochMilli(clock()).toString(), infos.map {
            val kind = if (it.isBot) SeatKind.BOT else if (it.profileId != null) SeatKind.PROFILE else SeatKind.GUEST
            SeatResult(it.id, kind, it.profileId, end.totalPoints(it.id), end.winner == it.id, it.turns, it.botTurns)
        })
    }

    val owes get() = pending.isNotEmpty()

    /** Pasa los resultados pendientes a la base. No toma el candado ni va en [tick]: si la base demora, la partida sigue. */
    suspend fun settle() {
        if (!owes || clock() < nextFlushAt) return
        nextFlushAt = clock() + RETRY_MS
        val done = withContext(Dispatchers.IO) {
            pending.filter { r ->
                try { record(r); true } catch (e: Exception) { log.warn("No se pudo guardar el resultado {}; se reintenta: {}", r.matchId, e.message); false }
            }
        }
        if (done.isEmpty()) return
        change {
            pending = pending - done.toSet()
            // Si esto falla, en el disco sigue pendiente y al arrancar se repite, sin contarse dos veces.
            if (!closed) try { persist(); rev++ } catch (e: java.io.IOException) { log.warn("No se pudo quitar un resultado ya guardado", e) }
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
                val id = Secrets.code(20)
                persist(named, true, id = id)
                state = named; started = true; matchId = id; resume()
            }
            Pause -> { if (!started) return EngineResult.Rejected("NOT_STARTED"); paused = true }
            Resume -> { if (!started) return EngineResult.Rejected("NOT_STARTED"); resume() }
            is SeatToBot -> {
                val s = seats.getOrNull(a.seat) ?: return EngineResult.Rejected("BAD_ID")
                if (s.vacant) return EngineResult.Rejected("SEAT_EMPTY")
                if (a.on) {
                    if (seats.none { it !== s && it.byPhone }) return PHONE_REQUIRED
                    s.takeover = true
                } else {
                    if (s.info.isBot) return EngineResult.Rejected("SEAT_IS_BOT")
                    if (s.client == null) return EngineResult.Rejected("SEAT_OFFLINE") // al volver lo recupera solo
                    val waited = waiting
                    s.takeover = false
                    if (waited && started && !paused) resume() // los plazos empiezan de nuevo
                }
            }
            Rematch -> {
                if (!started || !over) return EngineResult.Rejected("WRONG_PHASE")
                if (waiting) return PHONE_REQUIRED
                val fresh = GameEngine.newGame(seats.map { it.info.name }, Secrets.seed())
                val id = Secrets.code(20); val infos = seats.map { it.info.copy(turns = 0, botTurns = 0) }
                persist(fresh, infos = infos, id = id)
                infos.forEach { seats[it.id].info = it }
                state = fresh; matchId = id; discardUntil = null; resume()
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

    private suspend fun persist(
        s: GameState = state, isStarted: Boolean = started, infos: List<Seat> = seats.map { it.info },
        id: String? = matchId, due: List<MatchResult> = pending,
    ) {
        val file = SaveFile(
            gameId = gameId, rev = rev + 1, savedAt = Instant.ofEpochMilli(clock()).toString(),
            seats = infos, state = s, joinCode = joinCode, started = isStarted, matchId = id, pending = due,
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
        val r = play(p, a, byBot = true) ?: return true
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
            players = players.map { it.copy(name = seats[it.id].info.name) }, chat = this@GameRoom.chat.toList(),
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
        const val CHAT_LENGTH = 120; const val CHAT_KEPT = 30; const val CHAT_BURST = 5; const val CHAT_WINDOW_MS = 10_000L
        val BOT_NAMES = listOf("Brisa", "Marea", "Ancla", "Boya")
        val PHONE_REQUIRED = EngineResult.Rejected("PHONE_REQUIRED", "X14")
    }
}
