package ar.seiscostas.server

import ar.seiscostas.persistence.*
import ar.seiscostas.profiles.SqliteProfileStore
import ar.seiscostas.protocol.*
import io.ktor.client.*
import io.ktor.client.plugins.websocket.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import io.ktor.websocket.*
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.*
import kotlin.test.*

@OptIn(ExperimentalPathApi::class)
class ServerTest {
    private val dir: Path = Files.createTempDirectory("seis-costas-srv")
    private val cfg = Config(publicUrl = "http://192.168.0.10:8080", pairingCode = "FARO22", dataDir = dir, botDelayMs = 5)
    @AfterTest fun clean() = dir.deleteRecursively()

    private fun server(cfg: Config = this.cfg, test: suspend (HttpClient) -> Unit) = testApplication {
        application { seisCostas(cfg) }
        test(createClient { install(WebSockets) })
    }
    private suspend fun HttpClient.json(path: String, body: String, tv: String? = null) = post(path) {
        contentType(ContentType.Application.Json); setBody(body); tv?.let { bearerAuth(it) }
    }
    private suspend inline fun <reified T> HttpResponse.read(): T = ProtocolJson.decodeFromString(bodyAsText())
    private suspend fun HttpClient.pair() = json("/api/tv/pair", """{"code":"faro22"}""").read<PairResponse>().tvToken
    private suspend fun WebSocketSession.say(m: ClientMessage) = send(Frame.Text(ProtocolJson.encodeToString<ClientMessage>(m)))
    private suspend fun WebSocketSession.hear() = ProtocolJson.decodeFromString<ServerMessage>((incoming.receive() as Frame.Text).readText())

    @Test fun `partida por red y reanudación tras reiniciar`() {
        lateinit var tv: String; lateinit var game: GameResponse; lateinit var me: JoinResponse
        server { c ->
            tv = c.pair()
            game = c.json("/api/games", "{}", tv).read()
            assertEquals("http://192.168.0.10:8080/j/${game.joinCode}", game.joinUrl)
            assertTrue(game.qr.size >= 21 && game.qr.all { it.length == game.qr.size })
            me = c.json("/api/join", """{"joinCode":"${game.joinCode}","name":"Ana"}""").read()
            c.webSocket("/ws") tv@{
                say(Hello(gameId = game.gameId, role = Role.TV, token = tv))
                assertEquals("Ana", (((hear() as StateMessage).view) as PublicTvState).players[0].name)
                (1..3).forEach { say(Command(gameId = game.gameId, cmdId = "b$it", action = AddBot(it))) }
                c.webSocket("/ws") { // X14: hace falta un celular conectado para empezar
                    say(Hello(gameId = game.gameId, role = Role.PLAYER, token = me.playerToken)); hear()
                    this@tv.say(Command(gameId = game.gameId, cmdId = "s", action = StartGame))
                    while (true) { val m = this@tv.hear(); if (m is Ack && m.cmdId == "s") break; assertFalse(m is Reject, "$m") }
                }
            }
        }
        server { c ->
            assertEquals(game.gameId, c.get("/api/games") { bearerAuth(tv) }.read<List<SavedGame>>().single().gameId)
            c.webSocket("/ws") {
                say(Hello(gameId = game.gameId, role = Role.PLAYER, token = me.playerToken))
                val v = (hear() as StateMessage).view as PrivatePlayerState
                assertEquals(0 to true, v.playerId to v.publicState.paused)
            }
        }
    }

    @Test fun `rechaza credenciales y mensajes inválidos`() = server { c ->
        assertEquals(HttpStatusCode.Unauthorized, c.json("/api/games", "{}").status)
        assertEquals(HttpStatusCode.Unauthorized, c.json("/api/games", "{}", "falso").status)
        val tv = c.pair(); val g = c.json("/api/games", "{}", tv).read<GameResponse>()
        assertEquals(HttpStatusCode.NotFound, c.json("/api/games", """{"resume":"nada"}""", tv).status)
        assertEquals(HttpStatusCode.Conflict, c.json("/api/games", """{"resume":"../x"}""", tv).status)
        assertEquals(HttpStatusCode.BadRequest, c.json("/api/join", "{").status)
        assertEquals(HttpStatusCode.BadRequest, c.json("/api/join", """{"joinCode":"${g.joinCode}","name":"  "}""").status)
        assertEquals(HttpStatusCode.PayloadTooLarge, c.json("/api/join", "x".repeat(5000)).status)
        suspend fun closing(first: String): Int? { var r: CloseReason? = null
            c.webSocket("/ws") { send(Frame.Text(first)); r = closeReason.await() }; return r?.code?.toInt() }
        fun hello(id: String, t: String, role: Role) = ProtocolJson.encodeToString<ClientMessage>(Hello(gameId = id, role = role, token = t))
        assertEquals(4400, closing("hola"))
        assertEquals(4404, closing(hello("otra", tv, Role.TV)))
        assertEquals(4401, closing(hello(g.gameId, "falso", Role.PLAYER)))
        assertEquals(4401, closing(hello(g.gameId, tv, Role.PLAYER)))
        c.webSocket("/ws") {
            say(Hello(gameId = g.gameId, role = Role.TV, token = tv)); hear()
            send(Frame.Text("basura")); assertEquals("BAD_MESSAGE", (hear() as Reject).code)
        }
    }

    @Test fun `X13 la TV termina una partida abierta o guardada y ya no se reanuda`() = server { c ->
        val tv = c.pair()
        suspend fun end(id: String, t: String? = tv) = c.json("/api/games/$id/end", "{}", t).status
        suspend fun open() = c.get("/api/games") { bearerAuth(tv) }.read<List<SavedGame>>().filter { !it.finished }.map { it.gameId }
        val old = c.json("/api/games", "{}", tv).read<GameResponse>(); val now = c.json("/api/games", "{}", tv).read<GameResponse>()
        assertEquals(HttpStatusCode.Unauthorized, end(old.gameId, null))
        assertEquals(HttpStatusCode.NotFound, end("nada"))
        assertEquals(HttpStatusCode.Conflict, end("..%2Fx"))
        assertEquals(HttpStatusCode.OK, end(old.gameId)); assertEquals(listOf(now.gameId), open())
        assertEquals(HttpStatusCode.OK, end(now.gameId)); assertEquals(HttpStatusCode.OK, end(now.gameId)); assertEquals(emptyList(), open())
        for (g in listOf(old, now)) assertEquals(HttpStatusCode.NotFound, c.json("/api/games", """{"resume":"${g.gameId}"}""", tv).status)
        assertEquals(HttpStatusCode.Conflict, c.json("/api/join", """{"joinCode":"${now.joinCode}","name":"Ana"}""").status)
    }

    @Test fun `la lista marca la partida que está abierta en alguna pantalla`() = server { c ->
        val tv = c.pair()
        suspend fun list() = c.get("/api/games") { bearerAuth(tv) }.read<List<SavedGame>>().associate { it.gameId to it.live }
        val old = c.json("/api/games", "{}", tv).read<GameResponse>().gameId; val now = c.json("/api/games", "{}", tv).read<GameResponse>().gameId
        assertEquals(mapOf(old to false, now to false), list())
        c.webSocket("/ws") {
            say(Hello(gameId = now, role = Role.TV, token = tv)); hear()
            assertEquals(mapOf(old to false, now to true), list())
        }
        c.json("/api/games/$now/end", "{}", tv); repeat(2) { assertFalse(list().getValue(now)) }
    }

    @Test fun `otra partida vuelve a figurar abierta en la lista`() = server { c ->
        val tv = c.pair(); val g = c.json("/api/games", "{}", tv).read<GameResponse>()
        val me = c.json("/api/join", """{"joinCode":"${g.joinCode}","name":"Ana"}""").read<JoinResponse>()
        suspend fun listed() = c.get("/api/games") { bearerAuth(tv) }.read<List<SavedGame>>().single().let { it.finished to it.live }
        c.webSocket("/ws") tv@{
            suspend fun order(id: String, a: Action) { say(Command(gameId = g.gameId, cmdId = id, action = a)); while (true) { val m = hear(); assertFalse(m is Reject, "$m"); if (m is Ack && m.cmdId == id) break } }
            say(Hello(gameId = g.gameId, role = Role.TV, token = tv)); hear()
            (1..3).forEach { order("b$it", AddBot(it)) }
            c.webSocket("/ws") {
                say(Hello(gameId = g.gameId, role = Role.PLAYER, token = me.playerToken)); hear()
                order("s", StartGame)
                c.json("/api/games/${g.gameId}/end", "{}", tv); repeat(2) { assertEquals(true to false, listed()) }
                order("r", Rematch); assertEquals(false to true, listed())
            }
        }
    }

    @Test fun `varias salas a la vez, cada una con su código y su gente`() {
        lateinit var tv: String; lateinit var a: GameResponse; lateinit var b: GameResponse; lateinit var ana: JoinResponse; lateinit var beto: JoinResponse
        suspend fun WebSocketSession.names() = ((hear() as StateMessage).view as PublicTvState).players.map { it.name }.filter { it.isNotEmpty() }
        server { c ->
            tv = c.pair(); a = c.json("/api/games", "{}", tv).read()
            c.webSocket("/ws") first@{
                say(Hello(gameId = a.gameId, role = Role.TV, token = tv)); assertEquals(emptyList(), names())
                b = c.json("/api/games", "{}", tv).read() // con la primera abierta y sin cerrarla
                assertNotEquals(a.gameId to a.joinCode, b.gameId to b.joinCode)
                ana = c.json("/api/join", """{"joinCode":"${a.joinCode}","name":"Ana"}""").read()
                beto = c.json("/api/join", """{"joinCode":"${b.joinCode.lowercase()}","name":"Beto"}""").read()
                assertEquals(a.gameId to b.gameId, ana.gameId to beto.gameId)
                assertEquals(listOf("Ana"), names())
                c.webSocket("/ws") {
                    say(Hello(gameId = b.gameId, role = Role.TV, token = tv)); assertEquals(listOf("Beto"), names())
                    val list = c.get("/api/games") { bearerAuth(tv) }.read<List<SavedGame>>()
                    assertEquals(mapOf(a.joinCode to true, b.joinCode to true), list.associate { it.joinCode to it.live })
                    // Una conexión no puede mandar comandos a otra sala.
                    say(Command(gameId = a.gameId, cmdId = "x", action = AddBot(1))); assertEquals("BAD_MESSAGE", (hear() as Reject).code)
                }
                c.webSocket("/ws") { // la credencial de una sala no sirve en otra
                    say(Hello(gameId = a.gameId, role = Role.PLAYER, token = beto.playerToken)); assertEquals(4401, closeReason.await()?.code?.toInt())
                }
                // Terminar una no toca la otra.
                val extra = c.json("/api/games", "{}", tv).read<GameResponse>()
                assertEquals(HttpStatusCode.OK, c.json("/api/games/${extra.gameId}/end", "{}", tv).status)
                assertEquals(a.gameId, c.json("/api/games", """{"resume":"${a.gameId}"}""", tv).read<GameResponse>().gameId)
            }
        }
        server { c -> // tras reiniciar vuelven las dos
            for ((g, me) in listOf(a to ana, b to beto)) c.webSocket("/ws") {
                say(Hello(gameId = g.gameId, role = Role.PLAYER, token = me.playerToken)); assertIs<StateMessage>(hear())
            }
        }
    }

    @Test fun `una partida dañada no impide que vuelvan las otras salas`() {
        lateinit var a: GameResponse
        server { c -> a = c.newGame(c.pair()) }
        dir.resolve("games/rota.json").writeText("{")
        server { c -> assertEquals(HttpStatusCode.OK, c.json("/api/join", """{"joinCode":"${a.joinCode}","name":"Ana"}""").status) }
    }

    @Test fun `una sala terminada se libera recién cuando no queda nadie`() = server { c ->
        val tv = c.pair(); val g = c.newGame(tv)
        val me = c.json("/api/join", """{"joinCode":"${g.joinCode}","name":"Ana"}""").read<JoinResponse>()
        suspend fun code() = c.json("/api/join", """{"joinCode":"${g.joinCode}","name":"Beto"}""").read<ErrorResponse>().code
        c.webSocket("/ws") tv@{
            suspend fun order(id: String, a: Action) { say(Command(gameId = g.gameId, cmdId = id, action = a)); while (true) { val m = hear(); assertFalse(m is Reject, "$m"); if (m is Ack && m.cmdId == id) break } }
            say(Hello(gameId = g.gameId, role = Role.TV, token = tv)); hear()
            (1..3).forEach { order("b$it", AddBot(it)) }
            c.webSocket("/ws") {
                say(Hello(gameId = g.gameId, role = Role.PLAYER, token = me.playerToken)); hear()
                order("s", StartGame); c.json("/api/games/${g.gameId}/end", "{}", tv)
                c.newGame(tv); order("r", Rematch) // sigue en uso: crear otra sala no la cierra
                c.json("/api/games/${g.gameId}/end", "{}", tv)
            }
        }
        withTimeout(5_000) { while (code() != "BAD_CODE") { c.newGame(tv); delay(20) } }
    }

    @Test fun `se identifica sin pedir credenciales`() = server { c ->
        assertEquals(InfoResponse("seis-costas", PROTOCOL_VERSION), c.get("/api/info").read())
    }

    @Test fun `sirve los clientes web y nada más`() = server { c ->
        for (p in listOf("/", "/tv", "/j/ABC234", "/assets/style.css", "/assets/common.js", "/assets/board.js", "/assets/phone.js", "/assets/tv.js", "/assets/fx.js", "/assets/intro.js", "/assets/bienvenida.mp4", "/assets/faros.jpg", "/assets/bruma.png", "/instrucciones", "/assets/help.js", "/assets/rules.js", "/assets/awake.js", "/assets/quieto.mp4", "/assets/regreso.mp4", "/assets/faro-ambar.mp4", "/assets/faro-magenta.mp4", "/assets/faro-turquesa.mp4", "/assets/faro-hueso.mp4", "/assets/victoria-ambar.mp4", "/assets/victoria-magenta.mp4", "/assets/victoria-turquesa.mp4", "/assets/victoria-hueso.mp4", "/assets/pasarela-ambar.mp4", "/assets/pasarela-magenta.mp4", "/assets/pasarela-turquesa.mp4", "/assets/pasarela-hueso.mp4", "/assets/refugio-ambar.mp4", "/assets/refugio-magenta.mp4", "/assets/refugio-turquesa.mp4", "/assets/refugio-hueso.mp4", "/assets/travesia-ambar.mp4", "/assets/travesia-magenta.mp4", "/assets/travesia-turquesa.mp4", "/assets/travesia-hueso.mp4", "/assets/guardia-ambar.mp4", "/assets/guardia-magenta.mp4", "/assets/guardia-turquesa.mp4", "/assets/guardia-hueso.mp4", "/assets/vigia-ambar.mp4", "/assets/vigia-magenta.mp4", "/assets/vigia-turquesa.mp4", "/assets/vigia-hueso.mp4", "/assets/bruma.mp4", "/assets/seis-costas-tv.apk", "/app", "/assets/app.js", "/assets/guide.js", "/instrucciones"))
            assertEquals(HttpStatusCode.OK, c.get(p).status, p)
        for (p in listOf("/assets/logback.xml", "/assets/..%2Flogback.xml")) assertEquals(HttpStatusCode.NotFound, c.get(p).status, p)
    }

    @Test fun `el video se entrega por tramos, como piden Safari y las TV`() = server { c ->
        val all = c.get("/assets/bienvenida.mp4").readRawBytes()
        suspend fun part(r: String) = c.get("/assets/bienvenida.mp4") { header(HttpHeaders.Range, r) }
        val r = part("bytes=0-1")
        assertEquals(HttpStatusCode.PartialContent, r.status)
        assertEquals("bytes 0-1/${all.size}", r.headers[HttpHeaders.ContentRange])
        assertEquals(all.take(2), r.readRawBytes().toList())
        assertEquals(all.drop(all.size - 5), part("bytes=${all.size - 5}-").readRawBytes().toList())
        assertEquals(all.drop(all.size - 5), part("bytes=-5").readRawBytes().toList())
        for (bad in listOf("bytes=${all.size}-", "bytes=5-2", "bytes=-0", "bytes=-", "bytes=0-1,4-5", "nada"))
            assertEquals(HttpStatusCode.RequestedRangeNotSatisfiable, part(bad).status, bad)
    }

    @Test fun `limita los intentos de adivinar códigos`() = server { c ->
        repeat(10) { assertEquals(HttpStatusCode.Forbidden, c.json("/api/tv/pair", """{"code":"NO$it"}""").status) }
        assertEquals(HttpStatusCode.TooManyRequests, c.json("/api/tv/pair", """{"code":"FARO22"}""").status)
    }

    @Test fun `detrás de un proxy el límite es por persona, y sin proxy no se cree la cabecera`() {
        suspend fun HttpClient.guess(ip: String, code: String) = post("/api/tv/pair") {
            contentType(ContentType.Application.Json); setBody("""{"code":"$code"}"""); header("X-Forwarded-For", ip)
        }.status
        server(cfg.copy(trustProxy = true)) { c ->
            repeat(10) { c.guess("9.9.9.$it, 1.1.1.1", "NO") } // solo vale el último tramo, que agrega el proxy
            assertEquals(HttpStatusCode.TooManyRequests, c.guess("1.1.1.1", "FARO22"))
            assertEquals(HttpStatusCode.OK, c.guess("2.2.2.2", "FARO22"))
        }
        server(cfg.copy(trustProxy = true)) { c -> // Nginx → Traefik: los tramos internos no son la persona
            repeat(10) { c.guess("9.9.9.$it, 1.1.1.1, 10.10.0.10", "NO") }
            assertEquals(HttpStatusCode.TooManyRequests, c.guess("1.1.1.1, 10.10.0.10", "FARO22"))
            assertEquals(HttpStatusCode.OK, c.guess("2.2.2.2, 10.10.0.10", "FARO22"))
        }
        server { c ->
            repeat(10) { c.guess("1.1.1.$it", "NO") }
            assertEquals(HttpStatusCode.TooManyRequests, c.guess("2.2.2.2", "FARO22"))
        }
    }

    @Test fun `en la nube exige un código de TV largo`() {
        fun env(url: String, code: String?) = Config.fromEnv(buildMap { put("PUBLIC_URL", url); code?.let { put("TV_PAIRING_CODE", it) } })
        assertFailsWith<IllegalArgumentException> { env("https://juego.example", "FARO22") }
        assertFailsWith<IllegalArgumentException> { env("https://juego.example", null) }
        env("https://juego.example", "FARO22COSTA"); env("http://192.168.0.10:8080", "FARO22")
    }

    private suspend fun HttpClient.newGame(tv: String) = json("/api/games", "{}", tv).read<GameResponse>()
    private suspend fun HttpClient.enter(g: GameResponse, name: String, confirmed: Boolean = false) =
        json("/api/join", """{"joinCode":"${g.joinCode}","name":"$name","guest":false,"confirmed":$confirmed}""")
    private suspend fun HttpResponse.error() = read<ErrorResponse>().also { assertEquals(HttpStatusCode.Conflict, status) }

    @Test fun `el nombre es el perfil y se confirma la primera vez`() = server { c ->
        val tv = c.pair(); val g = c.newGame(tv)
        assertEquals("NAME_NEW", c.enter(g, "David").error().code)
        assertEquals(HttpStatusCode.OK, c.enter(g, "David", true).status)
        // Ya sentado: ni confirmando ni escribiéndolo distinto se llega a su asiento.
        for (n in listOf("David", "DAVÍD", " david ", "Da\u200Bvid")) for (sure in listOf(false, true)) assertEquals("NAME_SEATED", c.enter(g, n, sure).error().code, n)
        val other = c.newGame(tv)
        assertEquals(ErrorResponse("NAME_KNOWN", "David", 0), c.enter(other, "dávid").error())
        assertEquals(HttpStatusCode.OK, c.enter(other, "dávid", true).status)
        c.webSocket("/ws") {
            say(Hello(gameId = other.gameId, role = Role.TV, token = tv))
            assertEquals("David", ((hear() as StateMessage).view as PublicTvState).players[0].name)
        }
    }

    @Test fun `el invitado entra directo con cualquier nombre`() = server { c ->
        val g = c.newGame(c.pair()); c.enter(g, "David", true)
        assertEquals(HttpStatusCode.OK, c.json("/api/join", """{"joinCode":"${g.joinCode}","name":"David"}""").status)
    }

    @Test fun `dos celulares crean el mismo nombre a la vez y queda uno solo`() = server { c ->
        val g = c.newGame(c.pair())
        val all = coroutineScope { List(6) { async { c.enter(g, "Ana", true).let { if (it.status == HttpStatusCode.OK) "OK" else it.error().code } } }.awaitAll() }
        assertEquals(listOf("NAME_SEATED", "NAME_SEATED", "NAME_SEATED", "NAME_SEATED", "NAME_SEATED", "OK"), all.sorted())
    }

    @Test fun `sin el código de la partida no se averiguan nombres`() = server { c ->
        val g = c.newGame(c.pair()); c.enter(g, "David", true)
        assertEquals("BAD_CODE", c.enter(g.copy(joinCode = "NO"), "David").read<ErrorResponse>().code)
    }

    @Test fun `un nombre sin nada visible no sirve y con la partida llena no se crea el perfil`() = server { c ->
        val tv = c.pair(); val g = c.newGame(tv)
        assertEquals(HttpStatusCode.BadRequest, c.enter(g, "\u200B\u2060", true).status)
        for (n in 1..4) assertEquals(HttpStatusCode.OK, c.enter(g, "P$n", true).status)
        assertEquals("NO_SEAT", c.enter(g, "Tarde", true).error().code)
        assertEquals("NAME_NEW", c.enter(c.newGame(tv), "Tarde").error().code)
    }

    @Test fun `con la base de perfiles dañada se juega como invitado`() {
        dir.resolve("perfiles.db").writeText("esto no es una base".repeat(100))
        server { c ->
            val g = c.newGame(c.pair())
            assertEquals("PROFILES_UNAVAILABLE", c.enter(g, "David").error().code)
            assertEquals(HttpStatusCode.OK, c.json("/api/join", """{"joinCode":"${g.joinCode}","name":"David","guest":true}""").status)
        }
    }

    @Test fun `el ranking se ve solo desde la TV`() {
        SqliteProfileStore(dir).run {
            val ids = listOf("Ana", "Beto").map { findOrCreate(it).id }
            record(MatchResult("m1", "", ids.mapIndexed { i, p -> SeatResult(i, SeatKind.PROFILE, p, 10 - i, i == 0, 5, 0) }))
        }
        server { c ->
            assertEquals(HttpStatusCode.Unauthorized, c.get("/api/ranking").status)
            val tv = c.pair()
            assertEquals(listOf(RankRow(1, "Ana", 1, 1, 10.0), RankRow(2, "Beto", 0, 1, 9.0)), c.get("/api/ranking") { bearerAuth(tv) }.read())
            dir.resolve("perfiles.db").writeText("rota".repeat(500))
            assertEquals("PROFILES_UNAVAILABLE", c.get("/api/ranking") { bearerAuth(tv) }.error().code)
        }
    }
}
