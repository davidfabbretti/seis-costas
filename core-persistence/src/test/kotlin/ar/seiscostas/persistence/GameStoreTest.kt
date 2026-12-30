package ar.seiscostas.persistence

import ar.seiscostas.engine.GameEngine
import ar.seiscostas.protocol.*
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.*
import kotlin.test.*

@OptIn(ExperimentalPathApi::class)
class GameStoreTest {
    private lateinit var dir: Path
    private lateinit var store: FileGameStore
    @BeforeTest fun open() { dir = Files.createTempDirectory("seis-costas"); store = FileGameStore(dir) }
    @AfterTest fun close() = dir.deleteRecursively()

    private val base = GameEngine.newGame(List(4) { "J$it" }, 9)
    private fun snap(rev: Long, id: String = "g1") =
        SaveFile(gameId = id, rev = rev, savedAt = "2026-12-29T15:35:00Z", seats = List(4) { Seat(it, "J$it", it > 0) }, state = base.copy(rev = rev))

    @Test fun `guarda, reemplaza y recupera`() {
        assertNull(store.load("g1"))
        store.save(snap(1)); store.save(snap(2))
        assertEquals(snap(2), store.load("g1"))
        assertEquals(setOf("g1.json", "g1.bak"), dir.listDirectoryEntries().map { it.name }.toSet())
        assertEquals(listOf("g1"), store.list())
    }

    @Test fun `un corte al escribir no afecta lo guardado`() {
        store.save(snap(1))
        dir.resolve("g1.tmp").writeText("{\"schemaVer")
        assertEquals(1, store.load("g1")!!.rev)
        store.save(snap(2))
        assertEquals(2, store.load("g1")!!.rev)
    }

    @Test fun `si el principal está dañado usa el anterior y no lo pierde`() {
        store.save(snap(1)); store.save(snap(2))
        dir.resolve("g1.json").writeText("{ roto")
        assertEquals(1, store.load("g1")!!.rev)
        assertTrue(dir.resolve("g1.corrupt").exists())
        store.save(snap(3))
        assertEquals(1, FileGameStore(dir).let { dir.resolve("g1.json").writeText(""); it.load("g1")!!.rev })
    }

    @Test fun `C4 rechaza estados imposibles`() {
        val s = snap(1)
        store.save(s.copy(state = s.state.copy(bank = s.state.bank + (Resource.REED to 20))))
        assertFailsWith<InvalidSaveException> { store.load("g1") }
    }

    @Test fun `un esquema más nuevo no se toca`() {
        store.save(snap(1)); store.save(snap(2).copy(schemaVersion = 99))
        assertFailsWith<UnsupportedSchemaException> { store.load("g1") }
        assertTrue(dir.resolve("g1.json").exists())
    }

    @Test fun `una partida del esquema 1 se carga con sus asientos como invitados`() {
        store.save(snap(1))
        val now = dir.resolve("g1.json").readText()
        val old = now.replace("\"schemaVersion\":2", "\"schemaVersion\":1").replace(",\"matchId\":null,\"pending\":[]", "")
            .replace(",\"profileId\":null,\"turns\":0,\"botTurns\":0", "")
        assertFalse("profileId" in old || "\"pending\"" in old || old == now)
        dir.resolve("g1.json").writeText(old)
        assertEquals(snap(1), store.load("g1"))
    }

    @Test fun `el identificador no puede salir de la carpeta`() {
        listOf("../x", "a/b", "", "g1.json").forEach { assertFailsWith<IllegalArgumentException> { store.load(it) } }
    }

    @Test fun `la partida reanudada sigue igual`() {
        store.save(snap(5))
        val g = store.load("g1")!!.state
        val a = PlaceShelter(0)
        assertEquals(GameEngine.apply(base.copy(rev = 5), base.active, a), GameEngine.apply(g, g.active, a))
    }
}
