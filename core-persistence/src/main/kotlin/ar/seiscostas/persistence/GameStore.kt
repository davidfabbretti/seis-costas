package ar.seiscostas.persistence

import ar.seiscostas.engine.*
import ar.seiscostas.protocol.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.*
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.*
import kotlin.io.path.*

const val SCHEMA_VERSION = 2

@Serializable
data class Seat(
    val id: PlayerId, val name: String, val isBot: Boolean, val tokenHash: String? = null,
    /** null: invitado o bot. */
    val profileId: String? = null,
    /** Turnos terminados en esta partida y cuántos de ellos terminó un bot. */
    val turns: Int = 0, val botTurns: Int = 0,
)

@Serializable
data class SaveFile(
    val schemaVersion: Int = SCHEMA_VERSION, val gameId: String, val rev: Long, val savedAt: String,
    val seats: List<Seat>, val state: GameState,
    val joinCode: String = "", val started: Boolean = true,
    /** Identifica cada partida jugada: `gameId` se conserva en la revancha. null si todavía no empezó. */
    val matchId: String? = null,
    /** Resultados que todavía no pasaron a la base de perfiles. */
    val pending: List<MatchResult> = emptyList(),
)

class InvalidSaveException(message: String, cause: Throwable? = null) : Exception(message, cause)
class UnsupportedSchemaException(version: Int) : Exception("Autoguardado de una versión más nueva: $version")

interface GameStore {
    fun save(snapshot: SaveFile)
    /** null si la partida no existe. */
    fun load(gameId: String): SaveFile?
    /** Partidas guardadas, la más reciente primero. */
    fun list(): List<String>
}

/** Un JSON por partida, reemplazado de forma atómica, con la versión anterior en `.bak`. */
class FileGameStore(private val dir: Path) : GameStore {
    private val json = Json { encodeDefaults = true }

    init { dir.createDirectories() }

    /** Paso N: lleva un documento del esquema N al N + 1. */
    private val migrations: Map<Int, (JsonObject) -> JsonObject> = mapOf(
        1 to { it }, // el 2 solo agrega campos opcionales
    )

    private fun file(id: String, ext: String = "json"): Path {
        require(ID.matches(id)) { "gameId inválido" } // también impide salir de la carpeta
        return dir.resolve("$id.$ext")
    }

    @Synchronized override fun save(snapshot: SaveFile) {
        val main = file(snapshot.gameId)
        val tmp = file(snapshot.gameId, "tmp")
        FileChannel.open(tmp, CREATE, WRITE, TRUNCATE_EXISTING).use { ch ->
            val buf = ByteBuffer.wrap(json.encodeToString(snapshot).toByteArray())
            while (buf.hasRemaining()) ch.write(buf)
            ch.force(true)
        }
        if (main.exists()) {
            val old = file(snapshot.gameId, "bak.tmp")
            Files.copy(main, old, REPLACE_EXISTING)
            Files.move(old, file(snapshot.gameId, "bak"), ATOMIC_MOVE, REPLACE_EXISTING)
        }
        Files.move(tmp, main, ATOMIC_MOVE, REPLACE_EXISTING)
    }

    @Synchronized override fun load(gameId: String): SaveFile? {
        val main = file(gameId); val bak = file(gameId, "bak")
        if (main.exists()) {
            try { return read(main, gameId) } catch (e: InvalidSaveException) {
                // Se aparta para que el próximo guardado no pise el .bak sano.
                Files.move(main, file(gameId, "corrupt"), REPLACE_EXISTING)
                if (!bak.exists()) throw e
            }
        }
        return if (bak.exists()) read(bak, gameId) else null
    }

    override fun list(): List<String> = dir.listDirectoryEntries("*.{json,bak}")
        .sortedByDescending { it.getLastModifiedTime() }.map { it.nameWithoutExtension }.distinct()

    private fun read(path: Path, gameId: String): SaveFile {
        val save = try {
            var doc = json.parseToJsonElement(path.readText()).jsonObject
            var v = doc.getValue("schemaVersion").jsonPrimitive.int
            if (v > SCHEMA_VERSION) throw UnsupportedSchemaException(v)
            while (v < SCHEMA_VERSION) {
                val step = migrations[v] ?: throw InvalidSaveException("Sin migración desde el esquema $v")
                doc = JsonObject(step(doc) + ("schemaVersion" to JsonPrimitive(++v)))
            }
            json.decodeFromJsonElement<SaveFile>(doc)
        } catch (e: IllegalArgumentException) { throw InvalidSaveException("Autoguardado ilegible", e)
        } catch (e: NoSuchElementException) { throw InvalidSaveException("Autoguardado incompleto", e) }
        if (save.gameId != gameId) throw InvalidSaveException("El archivo es de otra partida")
        validate(save)
        return save
    }

    private companion object { val ID = Regex("[A-Za-z0-9_-]{1,64}") }
}

internal fun validate(save: SaveFile) {
    fun must(ok: Boolean, what: String) { if (!ok) throw InvalidSaveException("Autoguardado inconsistente: $what") }
    val g = save.state
    must(g.radius in 2..5, "radio")
    val seats = g.players.indices
    must(g.players.size == 4 && g.players.map { it.id } == seats.toList() && save.seats.map { it.id } == seats.toList(), "asientos")
    must(g.active in seats && g.first in seats, "turno")
    must(g.tiles.size == g.board.hexes.size && g.mist in g.tiles.indices, "tablero")
    must(g.buildings.all { (v, b) -> v in g.board.vertices.indices && b.owner in seats }, "construcciones")
    must(g.walkways.all { (e, p) -> e in g.board.edges.indices && p in seats }, "pasarelas")
    for (r in Resource.entries) {
        val hands = g.players.map { it.hand[r] ?: 0 }
        must((hands + (g.bank[r] ?: 0)).let { n -> n.all { it >= 0 } && n.sum() == Rules.BANK_PER_RESOURCE }, "recursos $r")
    }
    for (p in seats) {
        val kinds = g.buildings.values.filter { it.owner == p }.groupingBy { it.kind }.eachCount()
        must((kinds[BuildingKind.SHELTER] ?: 0) <= Rules.MAX_SHELTERS && (kinds[BuildingKind.LIGHTHOUSE] ?: 0) <= Rules.MAX_LIGHTHOUSES &&
            g.walkways.values.count { it == p } <= Rules.MAX_WALKWAYS, "piezas")
    }
    val ids = (g.deck + g.players.flatMap { it.cards }).map { it.id }
    must(ids.distinct().size == ids.size, "cartas repetidas")
}
