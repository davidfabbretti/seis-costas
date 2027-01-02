package ar.seiscostas.server

import ar.seiscostas.ai.HeuristicBot
import ar.seiscostas.ai.Profile
import ar.seiscostas.engine.GameEngine
import ar.seiscostas.engine.toPrivatePlayerState
import ar.seiscostas.engine.totalPoints
import ar.seiscostas.persistence.*
import ar.seiscostas.protocol.*
import kotlinx.coroutines.*
import java.io.IOException
import java.nio.file.Path
import kotlin.test.*

class GameRoomTest {
    private class Memory : GameStore {
        var last: SaveFile? = null; var broken = false; var onSave = {}
        override fun save(snapshot: SaveFile) { onSave(); if (broken) throw IOException("disco lleno"); last = snapshot }
        override fun load(gameId: String) = last
        override fun list() = listOfNotNull(last?.gameId)
    }

    private var now = 1_000_000L
    private val store = Memory()
    private val cfg = Config(publicUrl = "http://x", pairingCode = "X", dataDir = Path.of("."), botDelayMs = 10)
    private var n = 0

    private fun save(change: (SaveFile) -> SaveFile = { it }) = change(SaveFile(
        gameId = "g", rev = 0, savedAt = "", joinCode = "ABC234", started = false,
        seats = List(4) { Seat(it, "", false) }, state = GameEngine.newGame(List(4) { "" }, 4)))
    private val results = mutableListOf<MatchResult>(); private var dbBroken = false
    private fun room(s: SaveFile = save()) = GameRoom(s, store, cfg, { if (dbBroken) throw IOException("sin base"); results += it }) { now }

    private fun Client.drain() = generateSequence { out.tryReceive().getOrNull() }.toList()
    private suspend fun GameRoom.cmd(c: Client, a: Action, id: String = "c${n++}"): ServerMessage {
        c.drain(); handle(c, Command(gameId = "g", cmdId = id, action = a))
        return c.drain().first { it is Ack || it is Reject }
    }
    private suspend fun GameRoom.code(c: Client, a: Action) = (cmd(c, a) as? Reject)?.code
    private fun Client.tvView() = (drain().last { it is StateMessage } as StateMessage).view as PublicTvState

    private class Table(val room: GameRoom, val tv: Client, val phones: List<Client>, val tokens: List<String>)

    /** [humans] personas y el resto bots, ya iniciada. */
    private suspend fun table(humans: Int, profile: (Int) -> String? = { null }): Table {
        val r = room(); val tv = Client(null).also { r.attach(it) }
        val joined = List(humans) { r.join("P$it", profile(it))!! }
        val phones = joined.map { j -> Client(j.seat).also { r.attach(it) } }
        for (s in humans..3) assertNull(r.code(tv, AddBot(s)))
        assertNull(r.code(tv, StartGame))
        return Table(r, tv, phones, joined.map { it.token })
    }

    @Test fun `lobby, roles y pausa`() = runBlocking<Unit> {
        val r = room(); val tv = Client(null); r.attach(tv)
        assertEquals(Phase.LOBBY, tv.tvView().phase)
        assertEquals("SEATS_EMPTY", r.code(tv, StartGame))
        val j = r.join("Ana")!!
        assertEquals(j.seat, r.seatFor(j.token)); assertNull(r.seatFor("otro"))
        assertFalse(j.token in ProtocolJson.encodeToString(store.last!!))
        val phone = Client(j.seat); r.attach(phone)
        assertEquals("TV_ONLY", r.code(phone, StartGame))
        assertEquals("SEAT_TAKEN", r.code(tv, AddBot(0)))
        (1..3).forEach { r.cmd(tv, AddBot(it)) }
        assertNull(r.join("Tarde"))
        assertNull(r.code(tv, StartGame))
        assertEquals("PLAYERS_ONLY", r.code(tv, Roll))
        r.cmd(tv, Pause)
        assertEquals("PAUSED", r.code(phone, Roll))
    }

    @Test fun `el chat llega a toda la sala en cualquier fase, con límites y sin guardarse`() = runBlocking<Unit> {
        val r = room(); val tv = Client(null).also { r.attach(it) }
        val a = Client(r.join("Ana")!!.seat).also { r.attach(it) }; val b = Client(r.join("Beto")!!.seat).also { r.attach(it) }
        assertEquals("PLAYERS_ONLY", r.code(tv, Chat("hola")))
        val saved = store.last
        b.drain(); assertNull(r.code(a, Chat("  ho\nla\u202E 👋 ")))
        val line = listOf(ChatLine(1, 0, "hola 👋"))
        assertEquals(line, tv.tvView().chat)
        assertEquals(line, ((b.drain().last { it is StateMessage } as StateMessage).view as PrivatePlayerState).publicState.chat)
        assertSame(saved, store.last)
        for (bad in listOf("", "  \n ", "\u200B", "x".repeat(121))) assertEquals("BAD_TEXT", r.code(a, Chat(bad)))
        repeat(4) { assertNull(r.code(a, Chat("x".repeat(120)))) }
        assertEquals("CHAT_TOO_FAST", r.code(a, Chat("otro")))
        assertNull(r.code(b, Chat("yo sí"))) // el límite es de cada uno
        now += 10_000; assertNull(r.code(a, Chat("de nuevo")))
        // Repetir el envío no lo duplica, y se guardan los últimos 30.
        val first = r.cmd(b, Chat("una vez"), "igual"); assertEquals(first, r.cmd(b, Chat("una vez"), "igual"))
        assertEquals(1, tv.tvView().chat.count { it.text == "una vez" })
        repeat(30) { now += 10_000; assertNull(r.code(a, Chat("n$it"))) }
        assertEquals((0..29).map { "n$it" }, tv.tvView().chat.map { it.text })
        r.cmd(tv, AddBot(2)); r.cmd(tv, AddBot(3)); assertNull(r.code(tv, StartGame)); r.cmd(tv, Pause)
        now += 10_000; assertNull(r.code(a, Chat("en pausa")))
        assertFalse("en pausa" in ProtocolJson.encodeToString(store.last!!))
        r.finish(); now += 10_000; assertNull(r.code(a, Chat("buena partida")))
        r.close(); tv.drain(); r.handle(a, Command(gameId = "g", cmdId = "z", action = Chat("nadie"))); assertTrue(tv.drain().isEmpty())
    }

    @Test fun `repetir un cmdId no aplica dos veces`() = runBlocking<Unit> {
        val t = table(4); val p = t.phones[store.last!!.state.active]
        val a = PlaceShelter(0)
        val first = t.room.cmd(p, a, "x"); assertIs<Ack>(first)
        val rev = store.last!!.rev
        assertEquals(first, t.room.cmd(p, a, "x"))
        assertEquals(rev, store.last!!.rev)
        assertIs<Reject>(t.room.cmd(p, a, "y"))
    }

    @Test fun `comandos simultáneos se aplican una sola vez`() = runBlocking<Unit> {
        val t = table(4); val p = t.phones[store.last!!.state.active]; p.drain()
        withContext(Dispatchers.Default) {
            (0 until 20).map { v -> launch { t.room.handle(p, Command(gameId = "g", cmdId = "k$v", action = PlaceShelter(v))) } }.joinAll()
        }
        assertEquals(1, p.drain().count { it is Ack })
        assertEquals(1, store.last!!.state.buildings.size)
    }

    @Test fun `si no se puede guardar, no se aplica`() = runBlocking<Unit> {
        val t = table(4); val p = t.phones[store.last!!.state.active]
        store.broken = true
        assertEquals("STORAGE_ERROR", t.room.code(p, PlaceShelter(0)))
        store.broken = false
        assertNull(t.room.code(p, PlaceShelter(0)))
    }

    @Test fun `una conexión nueva reemplaza a la anterior`() = runBlocking<Unit> {
        val t = table(1); val old = t.phones[0]; val new = Client(0)
        t.room.attach(new)
        assertEquals(4409, old.closeCode.toInt())
        t.room.detach(old) // el cierre tardío de la vieja no desconecta a la nueva
        t.tv.drain(); t.room.attach(Client(null))
        assertTrue(t.tv.tvView().players[0].connected)
    }

    @Test fun `el bot entra al vencer el plazo y el jugador recupera su asiento`() = runBlocking<Unit> {
        val t = table(4); val seat = store.last!!.state.active
        t.room.detach(t.phones[seat])
        now += 59_000; t.room.tick()
        assertTrue(store.last!!.state.buildings.isEmpty())
        now += 1_000; t.room.tick(); now += 10; t.room.tick()
        assertEquals(1, store.last!!.state.buildings.size)
        assertTrue(t.tv.tvView().players[seat].isBot)
        t.room.attach(Client(seat))
        assertFalse(t.tv.tvView().players[seat].isBot)
    }

    @Test fun `L2 el descarte vencido lo resuelve un bot y la pausa detiene el plazo`() = runBlocking<Unit> {
        val hand = mapOf(Resource.REED to 8)
        val r = room(save { s -> s.copy(started = true, seats = List(4) { Seat(it, "P$it", false, "h$it") }, state = s.state.copy(
            phase = Phase.DISCARD, turn = 3, pendingDiscards = mapOf(2 to 4),
            players = s.state.players.map { if (it.id == 2) it.copy(hand = hand) else it },
            bank = s.state.bank + (Resource.REED to 11))) })
        val tv = Client(null); r.attach(tv); (0..3).forEach { r.attach(Client(it)) }
        now += 200_000; r.tick()
        assertNull(store.last) // cargada en pausa
        r.cmd(tv, Resume); assertEquals(90_000, run { r.attach(Client(null)); tv.tvView().remainingMs })
        now += 89_000; r.tick(); assertNull(store.last)
        now += 1_000; r.tick()
        assertEquals(4, store.last!!.state.players[2].hand.values.sum())
        assertEquals(Phase.MOVE_MIST, store.last!!.state.phase)
    }

    @Test fun `sin nadie conectado se pausa sola`() = runBlocking<Unit> {
        val t = table(1); t.room.detach(t.tv); t.room.detach(t.phones[0])
        t.room.tick(); now += 500_000; t.room.tick()
        val tv = Client(null); t.room.attach(tv)
        assertTrue(tv.tvView().paused)
    }

    @Test fun `un celular y tres bots terminan la partida`() = runBlocking<Unit> {
        val t = table(1); val me = HeuristicBot(Profile.entries[0]); var i = 0
        while (store.last!!.state.winner == null && i++ < 20_000) {
            now += 500; t.room.tick(); t.tv.drain()
            me.choose(store.last!!.state.toPrivatePlayerState(0), true)?.let { t.room.cmd(t.phones[0], it) }
        }
        assertNotNull(store.last!!.state.winner)
    }

    @Test fun `X14 sin un celular no se llena de bots ni empieza`() = runBlocking<Unit> {
        val r = room(); val tv = Client(null); r.attach(tv)
        (0..2).forEach { assertNull(r.code(tv, AddBot(it))) }
        assertEquals("PHONE_REQUIRED", r.code(tv, AddBot(3)))
        val seat = r.join("Ana")!!.seat
        assertEquals("PHONE_REQUIRED", r.code(tv, StartGame)) // entró, pero no está conectada
        r.attach(Client(seat))
        assertNull(r.code(tv, StartGame))
    }

    @Test fun `X14 si se van todos los celulares los bots esperan hasta que vuelva uno`() = runBlocking<Unit> {
        val t = table(1); val p = t.phones[0]
        assertEquals("PHONE_REQUIRED", t.room.code(t.tv, SeatToBot(0)))
        t.room.detach(p); val rev = store.last!!.rev
        repeat(20) { now += 30_000; t.room.tick() }
        assertEquals(rev, store.last!!.rev)
        val v = t.tv.tvView(); assertFalse(v.paused); assertFalse(v.players[0].isBot)
        val back = Client(0); t.room.attach(back)
        repeat(20) { now += 20; t.room.tick() }
        if (store.last!!.state.active == 0) back.drain().last().let { m ->
            assertNull(t.room.code(back, PlaceShelter(((m as StateMessage).view as PrivatePlayerState).legal.shelters.first())))
        }
        assertTrue(store.last!!.rev > rev)
    }

    @Test fun `X14 con otro celular jugando se puede ceder un asiento, pero no el último`() = runBlocking<Unit> {
        val t = table(2)
        assertNull(t.room.code(t.tv, SeatToBot(0)))
        assertEquals("PHONE_REQUIRED", t.room.code(t.tv, SeatToBot(1)))
    }

    @Test fun `X14 al volver el primer celular el descarte tiene el plazo completo`() = runBlocking<Unit> {
        val r = room(save { s -> s.copy(started = true, seats = List(4) { Seat(it, "P$it", false, "h$it") }, state = s.state.copy(
            phase = Phase.DISCARD, turn = 3, pendingDiscards = mapOf(2 to 4),
            players = s.state.players.map { if (it.id == 2) it.copy(hand = mapOf(Resource.REED to 8)) else it },
            bank = s.state.bank + (Resource.REED to 11))) })
        val tv = Client(null); r.attach(tv); r.cmd(tv, Resume)
        now += 200_000; r.tick(); assertNull(store.last)
        r.attach(Client(2)); assertEquals(90_000, tv.tvView().remainingMs)
        now += 89_000; r.tick(); assertNull(store.last)
        now += 1_000; r.tick(); assertTrue(store.last!!.state.pendingDiscards.isEmpty())
    }

    @Test fun `X13 terminar deja la partida sin ganador y nadie sigue jugando`() = runBlocking<Unit> {
        val t = table(1); val p = t.phones[0]
        t.room.cmd(t.tv, Pause); t.tv.drain(); p.drain()
        store.broken = true; assertFailsWith<IOException> { t.room.finish() }; assertFalse(t.room.over)
        store.broken = false; t.room.finish()
        val v = t.tv.tvView()
        assertEquals(Triple(Phase.GAME_OVER, null, false), Triple(v.phase, v.winnerId, v.paused))
        val mine = (p.drain().last() as StateMessage).view as PrivatePlayerState
        assertEquals(LegalActions() to 0, mine.legal to mine.mustDiscard)
        assertEquals("GAME_OVER", t.room.code(p, Roll))
        val rev = store.last!!.rev; now += 500_000; t.room.tick(); t.room.finish()
        assertEquals(rev, store.last!!.rev)
    }

    @Test fun `otra partida conserva la mesa y las credenciales`() = runBlocking<Unit> {
        val t = table(2); val r = t.room; val before = store.last!!
        assertEquals("WRONG_PHASE", r.code(t.tv, Rematch))
        r.finish()
        assertEquals("TV_ONLY", r.code(t.phones[0], Rematch))
        store.broken = true; assertEquals("STORAGE_ERROR", r.code(t.tv, Rematch)); assertTrue(r.over); store.broken = false
        t.phones.forEach { r.detach(it) }
        assertEquals("PHONE_REQUIRED", r.code(t.tv, Rematch)) // X14
        val back = Client(0); r.attach(back); back.drain()
        val rev = store.last!!.rev
        t.tv.drain(); r.handle(t.tv, Command(gameId = "g", cmdId = "otra", action = Rematch))
        val v = t.tv.tvView(); val after = store.last!!
        assertEquals(Phase.SETUP_SHELTER to null, v.phase to v.winnerId); assertFalse(v.paused)
        assertTrue(after.rev > rev); assertTrue(after.started)
        assertEquals(before.seats to before.joinCode, after.seats to after.joinCode)
        assertNotEquals(before.state.deck, after.state.deck)
        assertEquals(before.seats.map { it.name }, after.state.players.map { it.name })
        assertEquals(0, r.seatFor(t.tokens[0]))
        assertEquals(Phase.SETUP_SHELTER, ((back.drain().last() as StateMessage).view as PrivatePlayerState).publicState.phase)
        assertEquals("WRONG_PHASE", r.code(t.tv, Rematch))
        r.handle(t.tv, Command(gameId = "g", cmdId = "otra", action = Rematch)) // el reintento no arranca otra más
        assertEquals(after, store.last)
    }

    @Test fun `una partida cerrada no acepta conexiones, comandos ni guardados`() = runBlocking<Unit> {
        val t = table(4); val p = t.phones[store.last!!.state.active]
        t.room.close(); val rev = store.last!!.rev
        val late = Client(p.seat); t.room.attach(late) // pidió la sala justo antes del cambio
        assertEquals(4404, late.closeCode.toInt())
        t.room.handle(p, Command(gameId = "g", cmdId = "z", action = PlaceShelter(0)))
        t.room.handle(late, Command(gameId = "g", cmdId = "z2", action = PlaceShelter(0)))
        now += 500_000; t.room.tick()
        assertEquals(rev, store.last!!.rev)
        val lobby = room(); lobby.close(); assertNull(lobby.join("Tarde"))
    }

    @Test fun `si la conexión se corta mientras se guarda, disco y memoria quedan iguales`() = runBlocking<Unit> {
        val t = table(4); val p = t.phones[store.last!!.state.active]
        val saving = CompletableDeferred<Unit>(); val go = java.util.concurrent.CountDownLatch(1)
        store.onSave = { saving.complete(Unit); go.await() }
        val job = launch(Dispatchers.Default) { t.room.handle(p, Command(gameId = "g", cmdId = "z", action = PlaceShelter(0))) }
        saving.await(); job.cancel(); go.countDown(); job.join(); store.onSave = {}
        assertEquals(1, store.last!!.state.buildings.size)
        t.tv.drain(); t.room.attach(Client(null))
        assertEquals(1, t.tv.tvView().board.vertices.count { it.building != null })
        assertIs<Ack>(t.room.cmd(p, PlaceShelter(0), "z")) // el reintento recibe la respuesta original
    }

    /** Juega hasta que alguien gana, sin dejar que corran los reintentos después. */
    private suspend fun Table.playOut() {
        val bots = phones.map { HeuristicBot(Profile.entries[it.seat!!]) }; var i = 0
        while (store.last!!.state.winner == null && i++ < 40_000) {
            now += 500; room.tick(); tv.drain()
            for (p in phones) if (store.last!!.state.winner == null) bots[p.seat!!].choose(store.last!!.state.toPrivatePlayerState(p.seat), true)?.let { room.cmd(p, it) }
        }
        assertNotNull(store.last!!.state.winner)
    }

    @Test fun `el resultado de una mesa mixta se guarda una sola vez`() = runBlocking<Unit> {
        val t = table(2) { if (it == 0) "ana" else null }; t.playOut()
        val end = store.last!!.state
        repeat(3) { now += 60_000; t.room.settle() }
        val m = results.single()
        assertEquals(listOf(SeatKind.PROFILE, SeatKind.GUEST, SeatKind.BOT, SeatKind.BOT), m.seats.map { it.kind })
        assertEquals(listOf("ana", null, null, null), m.seats.map { it.profileId })
        assertEquals(end.winner, m.seats.single { it.won }.seat)
        assertEquals((0..3).map { end.totalPoints(it) }, m.seats.map { it.points })
        assertEquals(end.turn, m.seats.sumOf { it.turns }) // el que gana también jugó su turno
        assertEquals(listOf(0, 0, m.seats[2].turns, m.seats[3].turns), m.seats.map { it.botTurns })
        assertTrue(store.last!!.pending.isEmpty())
    }

    @Test fun `si la base falla el resultado espera, aun con otra partida empezada`() = runBlocking<Unit> {
        dbBroken = true
        val t = table(1) { "ana" }; t.playOut()
        now += 60_000; t.room.settle()
        val first = store.last!!; assertEquals(first.matchId, first.pending.single().matchId)
        assertNull(t.room.code(t.tv, Rematch))
        val again = store.last!!
        assertEquals(first.pending, again.pending); assertNotEquals(first.matchId, again.matchId)
        assertTrue(again.seats.all { it.turns == 0 && it.botTurns == 0 })
        dbBroken = false; now += 60_000; t.room.settle()
        assertEquals(first.pending, results); assertTrue(store.last!!.pending.isEmpty())
    }

    @Test fun `X13 y las mesas sin perfiles no dejan resultado`() = runBlocking<Unit> {
        table(1) { "ana" }.room.let { it.finish(); now += 60_000; it.settle() }
        assertTrue(store.last!!.pending.isEmpty())
        table(1).let { it.playOut(); now += 60_000; it.room.settle() }
        assertTrue(results.isEmpty())
    }

    @Test fun `un turno que termina un bot en lugar de la persona se anota`() = runBlocking<Unit> {
        val t = table(2) { "p$it" }
        assertNull(t.room.code(t.tv, SeatToBot(0)))
        val me = HeuristicBot(Profile.entries[1]); var i = 0
        while (store.last!!.state.turn < 6 && i++ < 5_000) {
            now += 500; t.room.tick()
            me.choose(store.last!!.state.toPrivatePlayerState(1), true)?.let { t.room.cmd(t.phones[1], it) }
        }
        val (a, b) = store.last!!.seats
        assertTrue(a.turns > 0 && b.turns > 0); assertEquals(a.turns to 0, a.botTurns to b.botTurns)
    }

    @Test fun `un perfil ocupa un solo asiento`() = runBlocking<Unit> {
        val r = room(); assertNotNull(r.join("Ana", "ana"))
        assertFailsWith<NameSeated> { r.join("ANA", "ana") }
        assertNotNull(r.join("Ana")) // un invitado puede llamarse igual
    }

    @Test fun `al arrancar se guardan los resultados que quedaron pendientes`() = runBlocking<Unit> {
        val due = MatchResult("m1", "", listOf(SeatResult(0, SeatKind.PROFILE, "ana", 10, true, 9, 0)))
        store.last = save { it.copy(started = true, matchId = "m1", pending = listOf(due), state = it.state.copy(phase = Phase.GAME_OVER, winner = 0)) }
        val lobby = Lobby(store, cfg, { if (dbBroken) throw IOException("sin base"); results += it }) { now }
        dbBroken = true; lobby.restore(); assertEquals(listOf(due), store.last!!.pending)
        dbBroken = false; lobby.restore(); assertEquals(listOf(due), results); assertTrue(store.last!!.pending.isEmpty())
    }

    @Test fun `un resultado pendiente se guarda aunque se haya abierto otra partida`() = runBlocking<Unit> {
        val saves = HashMap<String, SaveFile>()
        val many = object : GameStore {
            override fun save(snapshot: SaveFile) { saves[snapshot.gameId] = snapshot }
            override fun load(gameId: String) = saves[gameId]
            override fun list() = saves.keys.toList()
        }
        val due = MatchResult("m1", "", listOf(SeatResult(0, SeatKind.PROFILE, "ana", 10, true, 9, 0)))
        saves["g"] = save { it.copy(started = true, pending = listOf(due)) }
        val lobby = Lobby(many, cfg, { if (dbBroken) throw IOException("sin base"); results += it }) { now }
        dbBroken = true; lobby.open("g"); lobby.create()
        now += 60_000; lobby.settle(); assertEquals(listOf(due), saves["g"]!!.pending)
        dbBroken = false; now += 60_000; lobby.settle()
        assertEquals(listOf(due), results); assertTrue(saves["g"]!!.pending.isEmpty())
    }

    @Test fun `una base lenta no frena la partida`() = runBlocking<Unit> {
        val go = java.util.concurrent.CountDownLatch(1); val entered = CompletableDeferred<Unit>()
        val due = MatchResult("m1", "", emptyList())
        val r = GameRoom(save { it.copy(pending = listOf(due)) }, store, cfg, { entered.complete(Unit); go.await(4, java.util.concurrent.TimeUnit.SECONDS) }) { now }
        val slow = launch(Dispatchers.Default) { r.settle() }; entered.await()
        withTimeout(2_000) { r.tick(); assertNotNull(r.join("Ana")) }
        go.countDown(); slow.join(); assertTrue(store.last!!.pending.isEmpty()); assertEquals("Ana", store.last!!.seats[0].name)
    }

    @Test fun `la TV cede un asiento a un bot y lo devuelve`() = runBlocking<Unit> {
        val t = table(2); val (a, b) = t.phones
        assertNull(t.room.code(t.tv, SeatToBot(0)))
        t.tv.drain(); t.room.attach(Client(null)); t.tv.tvView().players[0].let { assertEquals(true to true, it.isBot to it.connected) }
        assertEquals("SEAT_TAKEN_BY_BOT", t.room.code(a, Roll))
        assertNull(t.room.code(t.tv, SeatToBot(0, on = false)))
        assertNotEquals("SEAT_TAKEN_BY_BOT", t.room.code(a, Roll))
        assertNull(t.room.code(t.tv, SeatToBot(0, on = false))) // repetirlo no cambia nada
        assertEquals("SEAT_IS_BOT", t.room.code(t.tv, SeatToBot(2, on = false)))
        assertNull(t.room.code(t.tv, SeatToBot(0))); t.room.detach(a)
        assertEquals("SEAT_OFFLINE", t.room.code(t.tv, SeatToBot(0, on = false)))
        assertEquals("PHONE_REQUIRED", t.room.code(t.tv, SeatToBot(1))) // X14
        assertEquals("TV_ONLY", t.room.code(b, SeatToBot(1, on = false)))
    }
}
