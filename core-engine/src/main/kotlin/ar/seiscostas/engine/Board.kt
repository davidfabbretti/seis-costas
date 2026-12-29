package ar.seiscostas.engine

import ar.seiscostas.protocol.Resource
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

/** Geometría fija de un tablero hexagonal. Los IDs dependen solo del radio, así que no se guarda. */
class Board private constructor(val radius: Int) {
    data class Hex(val id: Int, val q: Int, val r: Int, val vertices: List<Int>)
    data class Vertex(val id: Int, val x: Double, val y: Double)
    data class Edge(val id: Int, val a: Int, val b: Int) {
        fun other(v: Int) = if (v == a) b else a
    }

    val hexes: List<Hex>
    val vertices: List<Vertex>
    val edges: List<Edge>
    val edgesOf: List<List<Edge>>
    val hexesOf: List<List<Int>>
    val hexNeighbors: List<List<Int>>

    /** Aristas costeras en sentido horario desde el norte. */
    val coast: List<Int>

    init {
        // Retícula entera: x en medios radios, y en medias alturas. Evita comparar decimales.
        val corners = listOf(2 to 0, 1 to 1, -1 to 1, -2 to 0, -1 to -1, 1 to -1)
        val axial = (-radius..radius).flatMap { q -> (-radius..radius).map { r -> q to r } }
            .filter { (q, r) -> abs(q + r) <= radius }
        fun points(q: Int, r: Int) = corners.map { (dx, dy) -> (3 * q + dx) to (2 * r + q + dy) }
        val lattice = axial.flatMap { (q, r) -> points(q, r) }.distinct().sortedWith(compareBy({ it.second }, { it.first }))
        val index = lattice.withIndex().associate { it.value to it.index }
        val half = sqrt(3.0) / 2

        vertices = lattice.mapIndexed { i, (x, y) -> Vertex(i, x / 2.0, y * half) }
        hexes = axial.mapIndexed { i, (q, r) -> Hex(i, q, r, points(q, r).map(index::getValue)) }
        val sides = hexes.flatMap { h ->
            h.vertices.indices.map { i ->
                val a = h.vertices[i]; val b = h.vertices[(i + 1) % 6]
                minOf(a, b) to maxOf(a, b)
            }
        }
        edges = sides.distinct().sortedWith(compareBy({ it.first }, { it.second })).mapIndexed { i, (a, b) -> Edge(i, a, b) }
        edgesOf = vertices.map { v -> edges.filter { it.a == v.id || it.b == v.id } }
        hexesOf = vertices.map { v -> hexes.filter { v.id in it.vertices }.map { it.id } }
        hexNeighbors = hexes.map { h -> hexes.filter { o -> o.id != h.id && o.vertices.count { it in h.vertices } == 2 }.map { it.id } }

        val uses = sides.groupingBy { it }.eachCount()
        coast = edges.filter { uses.getValue(it.a to it.b) == 1 }.sortedBy { e ->
            val x = vertices[e.a].x + vertices[e.b].x
            val y = vertices[e.a].y + vertices[e.b].y
            atan2(x, -y).let { if (it < 0) it + 2 * PI else it }
        }.map { it.id }
    }

    fun neighbors(v: Int): List<Int> = edgesOf[v].map { it.other(v) }

    /** X9: posiciones propias para el tablero base; en otros radios se reparten parejo. */
    fun portEdges(): List<Int> =
        (if (radius == 2) BASE_PORTS else List(PORT_COUNT) { it * coast.size / PORT_COUNT }).map { coast[it] }

    companion object {
        private const val PORT_COUNT = 9
        private val BASE_PORTS = listOf(0, 4, 7, 10, 13, 17, 20, 23, 27)
        private val cache = ConcurrentHashMap<Int, Board>()

        fun of(radius: Int): Board {
            require(radius in 2..5) { "Radio no soportado: $radius" }
            return cache.getOrPut(radius) { Board(radius) }
        }
    }
}

/** C1, C2, C3, X2 y X9. En radios mayores se repiten las proporciones del tablero base. */
internal fun rollMap(board: Board, rng: Rng): Triple<List<Tile>, List<Port>, Int> {
    val baseTerrain: List<Resource?> =
        List(4) { Resource.REED } + List(4) { Resource.SALT } + List(4) { Resource.KELP } +
            List(3) { Resource.CORAL } + List(3) { Resource.SLATE } + null
    val baseNumbers = listOf(2, 12) + listOf(3, 4, 5, 6, 8, 9, 10, 11).flatMap { listOf(it, it) }
    val terrain = rng.shuffle(List(board.hexes.size) { baseTerrain[it % baseTerrain.size] })
    val numbers = List(terrain.count { it != null }) { baseNumbers[it % baseNumbers.size] }

    while (true) {
        val pool = rng.shuffle(numbers).iterator()
        val tiles = terrain.map { Tile(it, if (it == null) null else pool.next()) }
        val hot = tiles.indices.filter { tiles[it].number == 6 || tiles[it].number == 8 }
        if (hot.any { h -> board.hexNeighbors[h].any { it in hot } }) continue
        val kinds = rng.shuffle(List<Resource?>(4) { null } + Resource.entries)
        return Triple(tiles, board.portEdges().zip(kinds) { e, k -> Port(e, k) }, terrain.indexOf(null))
    }
}
