package ar.seiscostas.profiles

import ar.seiscostas.persistence.MatchResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException
import java.text.Normalizer
import java.util.Locale
import java.util.UUID
import kotlin.io.path.createDirectories
import kotlin.io.path.exists

/** [games]: partidas terminadas con ganador. */
data class PlayerProfile(val id: String, val name: String, val games: Int)

/** [average]: puntos totales por partida. */
data class RankEntry(val position: Int, val name: String, val wins: Int, val games: Int, val average: Double)

interface ProfileStore {
    fun find(name: String): PlayerProfile?
    fun findOrCreate(name: String): PlayerProfile
    /** Repetir un `matchId` no cambia nada. */
    fun record(result: MatchResult)
    /** Los primeros [limit], según docs/fase-1-contratos.md, sección 12. */
    fun ranking(limit: Int): List<RankEntry>
    /** Copia consistente en `respaldo/`. Sin base, no hace nada. Si a la base le faltan perfiles que el respaldo tiene, lo aparta en lugar de pisarlo. */
    fun backup()
}

/** Caracteres que no se ven: controles, formato, selectores de variante y los «blancos» que se usan para simular un nombre vacío. */
private val INVISIBLE = Regex("[\\p{Cc}\\p{Cf}\\x{34F}\\x{115F}\\x{1160}\\x{17B4}\\x{17B5}\\x{180B}-\\x{180F}\\x{2800}\\x{3164}\\x{FE00}-\\x{FE0F}\\x{FFA0}\\x{E0000}-\\x{E0FFF}]")

/** Lo que identifica a un nombre: sin mayúsculas, tildes, caracteres invisibles ni espacios de más. La ñ se conserva. */
fun nameKey(name: String): String =
    Normalizer.normalize(name, Normalizer.Form.NFC).lowercase(Locale.ROOT)
        .replace(INVISIBLE, "")
        .map { c -> if (c == 'ñ') "ñ" else Normalizer.normalize(c.toString(), Normalizer.Form.NFD).filter { it.category != CharCategory.NON_SPACING_MARK } }
        .joinToString("").split(Regex("[\\s\\p{Z}]+")).filter { it.isNotEmpty() }.joinToString(" ")

/**
 * Un archivo SQLite. Abre una conexión por operación: son pocas, y así una falla pasajera no deja nada roto.
 * Todo lanza excepción si la base no está disponible; quien llama decide cómo seguir.
 */
class SqliteProfileStore(private val dir: Path) : ProfileStore {
    private val file = dir.resolve("perfiles.db")

    override fun find(name: String): PlayerProfile? = use { it.byKey(nameKey(name)) }

    override fun findOrCreate(name: String): PlayerProfile {
        val key = nameKey(name)
        require(key.isNotEmpty()) { "Nombre vacío" }
        return use { c ->
            c.run("insert into profiles (id, name_key, name) values (?, ?, ?) on conflict (name_key) do nothing", UUID.randomUUID().toString(), key, name)
            c.byKey(key)!!
        }
    }

    override fun record(result: MatchResult) = use { c ->
        if (c.run("insert into matches (id, ended_at) values (?, ?) on conflict (id) do nothing", result.matchId, result.endedAt) == 0) return@use
        // Si el perfil ya no existe (se perdió la base), el resultado queda sin dueño.
        for (s in result.seats) c.run(
            "insert into results (match_id, seat, kind, profile_id, points, won, turns, bot_turns) values (?, ?, ?, (select id from profiles where id = ?), ?, ?, ?, ?)",
            result.matchId, s.seat, s.kind.name, s.profileId, s.points, s.won, s.turns, s.botTurns,
        )
    }

    override fun ranking(limit: Int): List<RankEntry> = use { c ->
        c.prepareStatement(RANKING).use { q ->
            q.setInt(1, limit)
            q.executeQuery().use { r -> buildList { while (r.next()) add(RankEntry(r.getInt(1), r.getString(2), r.getInt(3), r.getInt(4), r.getDouble(5))) } }
        }
    }

    @Synchronized override fun backup() {
        if (!file.exists()) return
        val folder = dir.resolve("respaldo").createDirectories()
        val tmp = folder.resolve("perfiles.tmp")
        Files.deleteIfExists(tmp)
        val last = folder.resolve("perfiles.db")
        val lost = connect().use { c -> c.run("vacuum into ?", tmp.toString()); last.exists() && c.lacks(last) }
        if (lost) Files.move(last, folder.resolve("perfiles-anterior-${UUID.randomUUID()}.db"), ATOMIC_MOVE)
        Files.move(tmp, last, ATOMIC_MOVE, REPLACE_EXISTING)
    }

    /** Los perfiles no se borran: si falta alguno de los de [old], esta base se perdió y se empezó de nuevo. */
    private fun Connection.lacks(old: Path): Boolean = try {
        run("attach database ? as old", old.toString())
        createStatement().use { s -> s.executeQuery("select exists (select 1 from old.profiles where id not in (select id from main.profiles))").use { it.next(); it.getBoolean(1) } }
    } catch (e: SQLException) { true } // ilegible: tampoco se pisa

    /** En una transacción: si algo falla, no queda nada a medias. */
    @Synchronized private fun <T> use(block: (Connection) -> T): T = connect().use { c ->
        c.autoCommit = false
        val done = block(c)
        c.commit()
        done
    }

    private fun connect(): Connection = DriverManager.getConnection("jdbc:sqlite:$file?foreign_keys=true&busy_timeout=5000").also { c ->
        try { c.migrate() } catch (e: Exception) { c.close(); throw e }
    }

    private fun Connection.migrate() {
        val v = createStatement().use { s -> s.executeQuery("pragma user_version").use { it.next(); it.getInt(1) } }
        check(v <= SCHEMA.size) { "La base de perfiles es de una versión más nueva: $v" }
        if (v == SCHEMA.size) return
        autoCommit = false
        createStatement().use { s ->
            SCHEMA.drop(v).flatten().forEach(s::execute)
            s.execute("pragma user_version = ${SCHEMA.size}")
        }
        commit(); autoCommit = true
    }

    private fun Connection.byKey(key: String): PlayerProfile? = prepareStatement(
        "select id, name, (select count(*) from results where profile_id = profiles.id) from profiles where name_key = ?",
    ).use { q -> q.setString(1, key); q.executeQuery().use { if (it.next()) PlayerProfile(it.getString(1), it.getString(2), it.getInt(3)) else null } }

    private fun Connection.run(sql: String, vararg args: Any?): Int =
        prepareStatement(sql).use { q -> args.forEachIndexed { i, a -> q.setObject(i + 1, a) }; q.executeUpdate() }

    private companion object {
        /** Solo partidas con dos personas o más que hayan jugado; ganar con más de la mitad de los turnos hechos por un bot no suma victoria. */
        const val RANKING = """
            with valid as (select match_id from results where kind <> 'BOT' and bot_turns < turns group by match_id having count(*) >= 2),
            totals as (
                select p.name, sum(r.won and 2 * r.bot_turns <= r.turns) as wins, count(*) as games, avg(r.points) as average
                from results r join profiles p on p.id = r.profile_id where r.match_id in (select match_id from valid) group by p.id
            )
            select rank() over (order by wins desc, average desc) as position, name, wins, games, average
            from totals order by position, games desc, name limit ?"""

        /** El paso N lleva del esquema N al N + 1. No se edita uno ya publicado: se agrega otro. */
        val SCHEMA = listOf(
            listOf(
                // Identificadores al azar: si la base se pierde, un guardado viejo no puede caer en el perfil de otro.
                "create table profiles (id text primary key, name_key text not null unique, name text not null, created_at text not null default current_timestamp)",
                "create table matches (id text primary key, ended_at text not null)",
                """create table results (match_id text not null references matches (id), seat integer not null, kind text not null,
                    profile_id text references profiles (id), points integer not null, won integer not null,
                    turns integer not null, bot_turns integer not null, primary key (match_id, seat))""",
                "create index results_profile on results (profile_id)",
            ),
        )
    }
}
