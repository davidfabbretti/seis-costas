package ar.seiscostas.profiles

import ar.seiscostas.persistence.*
import java.nio.file.Files
import java.nio.file.Path
import java.sql.DriverManager
import kotlin.io.path.*
import kotlin.test.*

@OptIn(ExperimentalPathApi::class)
class ProfileStoreTest {
    private val dir: Path = Files.createTempDirectory("seis-costas-perfiles")
    private val store = SqliteProfileStore(dir)
    @AfterTest fun clean() = dir.deleteRecursively()

    private fun match(id: String, vararg profiles: String?) = MatchResult(id, "2026-12-30T12:00:00Z", profiles.mapIndexed { i, p ->
        SeatResult(i, if (p == null) SeatKind.GUEST else SeatKind.PROFILE, p, 10 - i, i == 0, 12, i) })
    private fun <T> sql(q: String, read: (java.sql.ResultSet) -> T): T =
        DriverManager.getConnection("jdbc:sqlite:${dir.resolve("perfiles.db")}").use { c -> c.createStatement().executeQuery(q).use(read) }

    @Test fun `el mismo nombre escrito distinto es el mismo perfil`() {
        assertEquals("david x", nameKey("  DAVÍD   x "))
        assertEquals("ñata", nameKey("N\u0303ATA")) // ñ en dos caracteres, como la mandan algunos teclados
        assertNotEquals(nameKey("Ñata"), nameKey("Nata"))
        assertEquals("ana", nameKey("A\u200Bna\u2060"))
        assertEquals("", nameKey(" \u200B\u00A0 "))
        for (blank in listOf("\u3164", "\u115F", "\uFFA0", "\u2800", "\uDB40\uDC41", "\uFE0F")) assertEquals("david", nameKey("David$blank"))
    }

    @Test fun `se crea una sola vez y conserva el primer nombre`() {
        assertNull(store.find("David"))
        val p = store.findOrCreate("David")
        assertEquals("David" to 0, p.name to p.games)
        assertEquals(p, store.findOrCreate("DAVÍD")); assertEquals(p, SqliteProfileStore(dir).find("david"))
        assertFailsWith<IllegalArgumentException> { store.findOrCreate("\u200B") }
    }

    @Test fun `un resultado repetido no se cuenta dos veces`() {
        val a = store.findOrCreate("Ana"); val b = store.findOrCreate("Beto")
        repeat(2) { store.record(match("m1", a.id, b.id, null, null)) }
        store.record(match("m2", b.id, null, null, null))
        assertEquals(1 to 2, store.find("Ana")!!.games to store.find("Beto")!!.games)
        assertEquals(listOf(10, 1, 12, 0), sql("select points, won, turns, bot_turns from results where profile_id = '${a.id}'") { r -> r.next(); (1..4).map(r::getInt) })
        assertEquals(8, sql("select count(*) from results") { it.next(); it.getInt(1) })
    }

    @Test fun `un perfil que ya no existe deja el resultado sin dueño`() {
        val a = store.findOrCreate("Ana")
        store.record(match("m1", "perdido", a.id))
        assertEquals(1, store.find("Ana")!!.games)
        assertEquals(1, sql("select count(*) from results where profile_id is null") { it.next(); it.getInt(1) })
    }

    @Test fun `el respaldo se puede abrir y una base dañada no lo pisa`() {
        store.backup(); assertFalse(dir.resolve("respaldo").exists()) // sin base no hay nada que copiar
        store.findOrCreate("Ana"); store.backup(); store.findOrCreate("Beto"); store.backup()
        val copy = dir.resolve("respaldo/perfiles.db"); val good = copy.readBytes()
        val other = createTempDirectory(dir, "otra"); copy.copyTo(other.resolve("perfiles.db"))
        assertNotNull(SqliteProfileStore(other).find("Beto"))
        dir.resolve("perfiles.db").writeText("esto no es una base de datos".repeat(50))
        assertFails { store.find("Ana") }; assertFails { store.backup() }
        assertContentEquals(good, copy.readBytes())
    }

    /** Cada asiento: perfil (null, invitado; "bot", bot), puntos, turnos y turnos de bot. Gana el primero. */
    private fun play(id: String, vararg seats: List<Any?>) = store.record(MatchResult(id, "", seats.mapIndexed { i, (who, points, turns, byBot) ->
        val kind = when (who) { null -> SeatKind.GUEST; "bot" -> SeatKind.BOT; else -> SeatKind.PROFILE }
        SeatResult(i, kind, (who as String?).takeIf { kind == SeatKind.PROFILE }, points as Int, i == 0, turns as Int, byBot as Int) }))
    private fun ranked() = store.ranking(10).map { listOf(it.position, it.name, it.wins, it.games, it.average) }

    @Test fun `el ranking ordena por ganadas y desempata por promedio`() {
        assertEquals(emptyList(), ranked())
        val (a, b, c, d) = listOf("Ana", "Beto", "Caro", "Dani").map { store.findOrCreate(it).id }
        store.findOrCreate("Nunca jugó")
        play("m1", listOf(a, 10, 9, 0), listOf(b, 4, 9, 0)); play("m2", listOf(b, 10, 9, 0), listOf(a, 9, 9, 0))
        play("m3", listOf(c, 11, 9, 0), listOf(d, 2, 9, 0)); play("m4", listOf(null, 10, 9, 0), listOf(d, 2, 9, 0), listOf(c, 8, 9, 0))
        assertEquals(listOf(listOf(1, "Ana", 1, 2, 9.5), listOf(1, "Caro", 1, 2, 9.5), listOf(3, "Beto", 1, 2, 7.0), listOf(4, "Dani", 0, 2, 2.0)), ranked())
        assertEquals(listOf("Ana", "Caro"), store.ranking(2).map { it.name })
    }

    @Test fun `el ranking no cuenta partidas de una sola persona ni victorias jugadas por un bot`() {
        val (a, b) = listOf("Ana", "Beto").map { store.findOrCreate(it).id }
        play("sola", listOf(a, 10, 9, 0), listOf("bot", 5, 9, 9), listOf("bot", 5, 9, 9), listOf("bot", 5, 9, 9))
        play("ausente", listOf(a, 10, 9, 0), listOf(b, 5, 9, 9)) // la otra persona nunca terminó un turno
        assertEquals(emptyList(), ranked())
        play("invitado", listOf(a, 10, 10, 5), listOf(null, 5, 9, 0)) // justo la mitad: vale
        play("prestada", listOf(b, 10, 9, 5), listOf(a, 6, 9, 0))
        assertEquals(listOf(listOf(1, "Ana", 1, 2, 8.0), listOf(2, "Beto", 0, 1, 10.0)), ranked())
    }

    @Test fun `si la base se pierde, el respaldo anterior se aparta en lugar de pisarse`() {
        store.findOrCreate("Ana"); store.backup()
        val folder = dir.resolve("respaldo")
        for (lose in listOf<() -> Unit>({ dir.resolve("perfiles.db").deleteExisting() }, { dir.resolve("perfiles.db").writeText("") })) {
            lose(); store.findOrCreate("Beto"); store.backup(); store.backup()
        }
        val names = folder.listDirectoryEntries().map { f ->
            DriverManager.getConnection("jdbc:sqlite:$f").use { c -> c.createStatement().executeQuery("select name from profiles").use { it.next(); it.getString(1) } }
        }
        assertEquals(listOf("Ana", "Beto", "Beto"), names.sorted()) // dos apartados y el vigente
    }

    @Test fun `una base de una versión más nueva no se toca`() {
        store.findOrCreate("Ana")
        DriverManager.getConnection("jdbc:sqlite:${dir.resolve("perfiles.db")}").use { it.createStatement().execute("pragma user_version = 99") }
        assertFails { store.find("Ana") }
    }
}
