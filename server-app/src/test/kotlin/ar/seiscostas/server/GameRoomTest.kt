package ar.seiscostas.server

import ar.seiscostas.ai.HeuristicBot
import ar.seiscostas.ai.Profile
import ar.seiscostas.engine.GameEngine
import ar.seiscostas.engine.toPrivatePlayerState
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
    private fun room(s: SaveFile = save()) = GameRoom(s, store, cfg) { now }

    private fun Client.drain() = generateSequence { out.tryReceive().getOrNull() }.toList()
    private suspend fun GameRoom.cmd(c: Client, a: Action, id: String = "c${n++}"): ServerMessage {
        c.drain(); handle(c, Command(gameId = "g", cmdId = id, action = a))
        return c.drain().first { it is Ack || it is Reject }
    }
    private suspend fun GameRoom.code(c: Client, a: Action) = (cmd(c, a) as? Reject)?.code
    private fun Client.tvView() = (drain().last { it is StateMessage } as StateMessage).view as PublicTvState

    private class Table(val room: GameRoom, val tv: Client, val phones: List<Client>, val tokens: List<String>)

    /** [humans] personas y el resto bots, ya iniciada. */
    private suspend fun table(humans: Int): Table {
        val r = room(); val tv = Client(null).also { r.attach(it) }
        val joined = List(humans) { r.join("P$it")!! }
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
}
