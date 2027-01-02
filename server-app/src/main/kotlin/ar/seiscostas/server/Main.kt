package ar.seiscostas.server

import ar.seiscostas.persistence.FileGameStore
import ar.seiscostas.profiles.*
import ar.seiscostas.protocol.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.*
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.websocket.*
import io.nayuki.qrcodegen.QrCode
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import org.slf4j.LoggerFactory
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

@Serializable data class PairRequest(val code: String)
@Serializable data class PairResponse(val tvToken: String)
@Serializable data class GameRequest(val resume: String? = null)
@Serializable data class GameResponse(val gameId: String, val joinCode: String, val joinUrl: String, val qr: List<String>)
/** Con [guest] en false, [name] es un perfil: la primera vez hay que repetir el pedido con [confirmed]. */
@Serializable data class JoinRequest(val joinCode: String, val name: String, val guest: Boolean = true, val confirmed: Boolean = false)
@Serializable data class JoinResponse(val gameId: String, val playerId: PlayerId, val playerToken: String)
@Serializable data class RankRow(val position: Int, val name: String, val wins: Int, val games: Int, val average: Double)
/** Para que una app reconozca que la dirección es de un servidor de Seis Costas. */
@Serializable data class InfoResponse(val app: String, val protocol: Int)
@Serializable data class ErrorResponse(val code: String, val name: String? = null, val games: Int? = null)

fun main() {
    val cfg = Config.fromEnv(System.getenv())
    val log = LoggerFactory.getLogger("SeisCostas")
    log.info("Dirección para TV y celulares: {}", cfg.publicUrl)
    log.info("Código para emparejar la TV: {}", cfg.pairingCode)
    embeddedServer(CIO, port = cfg.port, host = "0.0.0.0") { seisCostas(cfg) }.start(wait = true)
}

private suspend fun ApplicationCall.fail(status: HttpStatusCode, code: String) = respond(status, ErrorResponse(code))

private suspend inline fun <reified T : Any> ApplicationCall.body(): T? {
    val size = request.contentLength()
    if (size == null || size > 4096) { fail(HttpStatusCode.PayloadTooLarge, "BAD_SIZE"); return null }
    return try { ProtocolJson.decodeFromString<T>(receiveText()) } catch (e: IllegalArgumentException) {
        fail(HttpStatusCode.BadRequest, "BAD_MESSAGE"); null
    }
}

fun Application.seisCostas(cfg: Config, clock: () -> Long = System::currentTimeMillis) {
    val profiles: ProfileStore = SqliteProfileStore(cfg.dataDir)
    val store = FileGameStore(cfg.dataDir.resolve("games"))
    val tokens = TvTokens(cfg.dataDir)
    val lobby = Lobby(store, cfg, profiles::record, clock)
    val attempts = Attempts(clock = clock)
    runBlocking(Dispatchers.IO) { lobby.restore() }
    launch(Dispatchers.Default) { lobby.run() }
    launch(Dispatchers.IO) {
        while (true) {
            try { profiles.backup() } catch (e: Exception) { log.error("No se pudo respaldar la base de perfiles", e) }
            delay(24.hours)
        }
    }

    install(ContentNegotiation) { json(ProtocolJson) }
    install(WebSockets) {
        pingPeriod = 10.seconds
        timeout = 15.seconds
        maxFrameSize = 16 * 1024
    }

    suspend fun ApplicationCall.isTv(): Boolean {
        val ok = request.header(HttpHeaders.Authorization)?.removePrefix("Bearer ")?.let(tokens::isValid) == true
        if (!ok) fail(HttpStatusCode.Unauthorized, "BAD_TOKEN")
        return ok
    }

    /** Ejecuta [check] con límite de intentos errados. */
    suspend fun ApplicationCall.guess(check: () -> Boolean): Boolean {
        val who = (if (cfg.trustProxy) clientOf(request.headers.getAll("X-Forwarded-For").orEmpty()) else null) ?: request.local.remoteHost
        if (attempts.blocked(who)) { fail(HttpStatusCode.TooManyRequests, "TOO_MANY_ATTEMPTS"); return false }
        if (!check()) { attempts.fail(who); application.log.info("Código equivocado desde {}", who.filter { it.isLetterOrDigit() || it in ".:" }.take(45)); fail(HttpStatusCode.Forbidden, "BAD_CODE"); return false }
        return true
    }

    routing {
        get("/health") { call.respondText("ok") }
        get("/api/info") { call.respond(InfoResponse("seis-costas", PROTOCOL_VERSION)) }

        get("/") { call.asset("index.html") }
        get("/j/{joinCode}") { call.asset("index.html") }
        get("/tv") { call.asset("tv.html") }
        get("/instrucciones") { call.asset("help.html") }
        get("/app") { call.asset("app.html") }
        get("/assets/{file}") { call.asset(call.parameters["file"].orEmpty()) }

        post("/api/tv/pair") {
            val req = call.body<PairRequest>() ?: return@post
            if (call.guess { Secrets.same(req.code.trim().uppercase(), cfg.pairingCode.uppercase()) })
                call.respond(PairResponse(withContext(Dispatchers.IO) { tokens.issue() }))
        }

        get("/api/games") { if (call.isTv()) call.respond(withContext(Dispatchers.IO) { lobby.list() }) }

        get("/api/ranking") {
            if (!call.isTv()) return@get
            val rows = try { withContext(Dispatchers.IO) { profiles.ranking(10) } } catch (e: Exception) {
                if (e is CancellationException) throw e
                call.application.log.error("No se puede leer el ranking", e)
                return@get call.fail(HttpStatusCode.Conflict, "PROFILES_UNAVAILABLE")
            }
            call.respond(rows.map { RankRow(it.position, it.name, it.wins, it.games, it.average) })
        }

        post("/api/games") {
            if (!call.isTv()) return@post
            val req = call.body<GameRequest>() ?: return@post
            val room = try {
                withContext(Dispatchers.IO) { if (req.resume == null) lobby.create() else lobby.open(req.resume) }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                call.application.log.warn("No se pudo abrir la partida", e)
                return@post call.fail(HttpStatusCode.Conflict, "CANNOT_OPEN")
            } ?: return@post call.fail(HttpStatusCode.NotFound, "NOT_FOUND")
            val url = "${cfg.publicUrl}/j/${room.joinCode}"
            val qr = QrCode.encodeText(url, QrCode.Ecc.MEDIUM)
            val rows = (0 until qr.size).map { y -> String(CharArray(qr.size) { x -> if (qr.getModule(x, y)) '1' else '0' }) }
            call.respond(GameResponse(room.gameId, room.joinCode, url, rows))
        }

        post("/api/games/{id}/end") {
            if (!call.isTv()) return@post
            val done = try { withContext(Dispatchers.IO) { lobby.end(call.parameters["id"].orEmpty()) } } catch (e: Exception) {
                if (e is CancellationException) throw e
                call.application.log.warn("No se pudo terminar la partida", e)
                return@post call.fail(HttpStatusCode.Conflict, "CANNOT_END")
            }
            if (done) call.respond(HttpStatusCode.OK, emptyMap<String, String>()) else call.fail(HttpStatusCode.NotFound, "NOT_FOUND")
        }

        post("/api/join") {
            val req = call.body<JoinRequest>() ?: return@post
            val name = req.name.filter { !it.isISOControl() }.trim()
            if (name.isEmpty() || name.length > 16 || !req.guest && nameKey(name).isEmpty()) return@post call.fail(HttpStatusCode.BadRequest, "BAD_NAME")
            val room = lobby.byCode(req.joinCode.trim().uppercase())
            if (!call.guess { room != null }) return@post
            suspend fun conflict(e: ErrorResponse) = call.respond(HttpStatusCode.Conflict, e)
            val profile = if (req.guest) null else {
                if (!room!!.hasRoom()) return@post conflict(ErrorResponse("NO_SEAT")) // sin lugar no se crea el perfil
                val p = try {
                    withContext(Dispatchers.IO) { profiles.find(name) ?: if (req.confirmed) profiles.findOrCreate(name.replace(Regex("\\s+"), " ")) else null }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    call.application.log.error("No se puede usar la base de perfiles", e)
                    return@post conflict(ErrorResponse("PROFILES_UNAVAILABLE"))
                } ?: return@post conflict(ErrorResponse("NAME_NEW"))
                if (room.hasProfile(p.id)) return@post conflict(ErrorResponse("NAME_SEATED"))
                if (!req.confirmed) return@post conflict(ErrorResponse("NAME_KNOWN", p.name, p.games))
                p
            }
            val j = try { room!!.join(profile?.name ?: name, profile?.id) } catch (e: NameSeated) { return@post conflict(ErrorResponse("NAME_SEATED")) }
                ?: return@post conflict(ErrorResponse("NO_SEAT"))
            call.respond(JoinResponse(room.gameId, j.seat, j.token))
        }

        webSocket("/ws") {
            val hello = withTimeoutOrNull(10.seconds) { (incoming.receiveCatching().getOrNull() as? Frame.Text)?.let(::decode) as? Hello }
            if (hello == null || hello.v != PROTOCOL_VERSION) return@webSocket close(CloseReason(4400, "BAD_HELLO"))
            val room = lobby.room(hello.gameId) ?: return@webSocket close(CloseReason(4404, "GAME_NOT_ACTIVE"))
            val seat = if (hello.role == Role.PLAYER) room.seatFor(hello.token) else null
            if (if (hello.role == Role.TV) !tokens.isValid(hello.token) else seat == null)
                return@webSocket close(CloseReason(4401, "BAD_TOKEN"))

            val client = Client(seat)
            val writer = launch {
                for (m in client.out) send(Frame.Text(ProtocolJson.encodeToString<ServerMessage>(m)))
                close(CloseReason(client.closeCode, client.closeReason))
            }
            try {
                room.attach(client)
                for (frame in incoming) {
                    val m = (frame as? Frame.Text)?.let(::decode)
                    if (m is Command && m.gameId == room.gameId && m.cmdId.length in 1..64) room.handle(client, m)
                    else client.send(Reject(gameId = room.gameId, cmdId = "", code = "BAD_MESSAGE"))
                }
            } finally {
                withContext(NonCancellable) { room.detach(client) }
                writer.cancel()
            }
        }
    }
}

private val ASSETS = mapOf(
    "index.html" to ContentType.Text.Html, "tv.html" to ContentType.Text.Html, "style.css" to ContentType.Text.CSS,
    "common.js" to ContentType.Text.JavaScript, "board.js" to ContentType.Text.JavaScript,
    "phone.js" to ContentType.Text.JavaScript, "tv.js" to ContentType.Text.JavaScript, "fx.js" to ContentType.Text.JavaScript,
    "help.html" to ContentType.Text.Html, "help.js" to ContentType.Text.JavaScript, "rules.js" to ContentType.Text.JavaScript,
    "app.html" to ContentType.Text.Html, "app.js" to ContentType.Text.JavaScript, "guide.js" to ContentType.Text.JavaScript,
    "awake.js" to ContentType.Text.JavaScript, "chat.js" to ContentType.Text.JavaScript, "quieto.mp4" to ContentType.Video.MP4, "regreso.mp4" to ContentType.Video.MP4,
    "intro.js" to ContentType.Text.JavaScript, "bienvenida.mp4" to ContentType.Video.MP4, "faros.jpg" to ContentType.Image.JPEG,
    "bruma.png" to ContentType.Image.PNG, "faro-ambar.mp4" to ContentType.Video.MP4, "faro-magenta.mp4" to ContentType.Video.MP4,
    "faro-turquesa.mp4" to ContentType.Video.MP4, "faro-hueso.mp4" to ContentType.Video.MP4,
    "victoria-ambar.mp4" to ContentType.Video.MP4, "victoria-magenta.mp4" to ContentType.Video.MP4,
    "victoria-turquesa.mp4" to ContentType.Video.MP4, "victoria-hueso.mp4" to ContentType.Video.MP4,
    "pasarela-ambar.mp4" to ContentType.Video.MP4, "pasarela-magenta.mp4" to ContentType.Video.MP4, "pasarela-turquesa.mp4" to ContentType.Video.MP4, "pasarela-hueso.mp4" to ContentType.Video.MP4,
    "refugio-ambar.mp4" to ContentType.Video.MP4, "refugio-magenta.mp4" to ContentType.Video.MP4, "refugio-turquesa.mp4" to ContentType.Video.MP4, "refugio-hueso.mp4" to ContentType.Video.MP4,
    "travesia-ambar.mp4" to ContentType.Video.MP4, "travesia-magenta.mp4" to ContentType.Video.MP4, "travesia-turquesa.mp4" to ContentType.Video.MP4, "travesia-hueso.mp4" to ContentType.Video.MP4,
    "guardia-ambar.mp4" to ContentType.Video.MP4, "guardia-magenta.mp4" to ContentType.Video.MP4, "guardia-turquesa.mp4" to ContentType.Video.MP4, "guardia-hueso.mp4" to ContentType.Video.MP4,
    "vigia-ambar.mp4" to ContentType.Video.MP4, "vigia-magenta.mp4" to ContentType.Video.MP4, "vigia-turquesa.mp4" to ContentType.Video.MP4, "vigia-hueso.mp4" to ContentType.Video.MP4, "bruma.mp4" to ContentType.Video.MP4,
    "seis-costas-tv.apk" to ContentType("application", "vnd.android.package-archive"),
)

/** Solo se sirven los archivos de la lista. */
private suspend fun ApplicationCall.asset(name: String) {
    val type = ASSETS[name] ?: return fail(HttpStatusCode.NotFound, "NOT_FOUND")
    val bytes = withContext(Dispatchers.IO) { Config::class.java.getResourceAsStream("/web/$name")!!.use { it.readBytes() } }
    val media = !type.match(ContentType.Text.Any)
    response.header(HttpHeaders.CacheControl, if (media) "public, max-age=86400" else "no-cache")
    response.header("Content-Security-Policy", "default-src 'self'; connect-src 'self' ws: wss:; frame-ancestors 'none'")
    response.header("X-Content-Type-Options", "nosniff")
    response.header("Referrer-Policy", "no-referrer")
    if (!media) return respondBytes(bytes, type.withCharset(Charsets.UTF_8))
    // Safari y muchas TV solo reproducen video si el servidor responde por tramos.
    response.header(HttpHeaders.AcceptRanges, "bytes")
    val asked = request.header(HttpHeaders.Range) ?: return respondBytes(bytes, type)
    val part = rangeOf(asked, bytes.size)
    response.header(HttpHeaders.ContentRange, "bytes ${part?.let { "${it.first}-${it.last}" } ?: "*"}/${bytes.size}")
    if (part == null) respond(HttpStatusCode.RequestedRangeNotSatisfiable) else respondBytes(bytes.copyOfRange(part.first, part.last + 1), type, HttpStatusCode.PartialContent)
}

/** Un solo tramo de una cabecera Range (`bytes=a-b`, `bytes=a-` o `bytes=-n`), o nulo si no se puede cumplir. */
internal fun rangeOf(header: String, size: Int): IntRange? {
    val (a, b) = Regex("""bytes=(\d{0,18})-(\d{0,18})""").matchEntire(header.trim())?.destructured ?: return null
    val from = if (a.isEmpty()) size - (b.toLongOrNull() ?: return null).coerceAtMost(size.toLong()) else a.toLong()
    val to = if (a.isEmpty() || b.isEmpty()) size - 1L else b.toLong().coerceAtMost(size - 1L)
    return if (from in 0..to) from.toInt()..to.toInt() else null
}

private fun decode(f: Frame.Text): ClientMessage? =
    try { ProtocolJson.decodeFromString<ClientMessage>(f.readText()) } catch (e: IllegalArgumentException) { null }
