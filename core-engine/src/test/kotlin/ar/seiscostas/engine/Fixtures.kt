package ar.seiscostas.engine

import ar.seiscostas.protocol.*
import kotlin.test.assertEquals
import kotlin.test.assertIs

val NAMES = listOf("Ana", "Beto", "Caro", "Dani")
val R = Resource.REED; val C = Resource.CORAL; val S = Resource.SALT; val K = Resource.KELP; val L = Resource.SLATE

fun res(vararg p: Pair<Resource, Int>): Resources = mapOf(*p)

/** Turno 5 del asiento 0, sin piezas en el tablero. */
fun game(phase: Phase = Phase.BUILD, seed: Long = 1) =
    GameEngine.newGame(NAMES, seed).copy(phase = phase, active = 0, first = 0, turn = 5)

fun GameState.hand(p: PlayerId, r: Resources) = copy(
    players = players.map { if (it.id == p) it.copy(hand = r) else it },
    bank = (bank + players[p].hand).less(r),
)
fun GameState.cards(p: PlayerId, vararg k: CardKind, bought: Int = 1) =
    copy(players = players.map { pl -> if (pl.id == p) pl.copy(cards = k.mapIndexed { i, x -> Card(100 + i, x, bought) }) else pl })
fun GameState.shelter(p: PlayerId, v: Int) = copy(buildings = buildings + (v to Building(p, BuildingKind.SHELTER)))
fun GameState.lighthouse(p: PlayerId, v: Int) = copy(buildings = buildings + (v to Building(p, BuildingKind.LIGHTHOUSE)))
fun GameState.walkway(p: PlayerId, vararg e: Int) = copy(walkways = walkways + e.map { it to p })

fun GameState.ok(p: PlayerId, a: PlayerAction): GameState =
    when (val r = GameEngine.apply(this, p, a)) {
        is EngineResult.Ok -> r.state
        is EngineResult.Rejected -> throw AssertionError("$a rechazada: ${r.code} ${r.ruleId}")
    }
fun GameState.refused(p: PlayerId, a: PlayerAction, code: String, rule: String? = null) {
    val r = assertIs<EngineResult.Rejected>(GameEngine.apply(this, p, a), "$a debía rechazarse")
    assertEquals(code to rule, r.code to r.ruleId)
}

/** Vértices de una vuelta al hexágono central y las aristas que los unen, en orden. */
val B = Board.of(2)
val CENTER = B.hexes.first { it.q == 0 && it.r == 0 }
val RING = CENTER.vertices
fun edge(a: Int, b: Int) = B.edges.first { setOf(it.a, it.b) == setOf(a, b) }.id
val RING_EDGES = RING.indices.map { edge(RING[it], RING[(it + 1) % 6]) }
fun outward(i: Int) = B.edgesOf[RING[i]].first { it.id !in RING_EDGES }

/** Prueba semillas hasta que la tirada cumple [want]. */
fun GameState.rolling(want: (Int) -> Boolean): GameState =
    (1L..5000).map { copy(rng = it, phase = Phase.PRE_ROLL) }.first { want(it.ok(active, Roll).dice.sum()) }.ok(active, Roll)
