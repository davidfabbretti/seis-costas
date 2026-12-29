package ar.seiscostas.engine

import ar.seiscostas.protocol.*
import kotlin.random.Random
import kotlin.test.*

/** Partidas completas al azar: todo lo que la vista privada ofrece debe ser aceptado por el motor. */
class PlaythroughTest {
    private fun choose(g: GameState, p: PlayerId, rnd: Random): PlayerAction {
        val v = g.toPrivatePlayerState(p); val l = v.legal
        if (g.phase == Phase.DISCARD) {
            return Discard(v.hand.flatMap { (r, n) -> List(n) { r } }.shuffled(rnd).take(v.mustDiscard).groupingBy { it }.eachCount())
        }
        val all = buildList<PlayerAction> {
            l.shelters.forEach { add(if (g.phase == Phase.SETUP_SHELTER) PlaceShelter(it) else BuildShelter(it)) }
            l.walkways.forEach { add(if (g.phase == Phase.SETUP_WALKWAY) PlaceWalkway(it) else BuildWalkway(it)) }
            l.lighthouses.forEach { add(BuildLighthouse(it)) }
            l.hexes.forEach { add(MoveMist(it)) }
            l.stealTargets.forEach { add(Steal(it)) }
            l.cards.forEach { id ->
                val left = g.bank.flatMap { (r, n) -> List(n) { r } }.shuffled(rnd).take(2).groupingBy { it }.eachCount()
                add(PlayCard(id, left, Resource.entries.random(rnd)))
            }
            l.bankRates.keys.forEach { r ->
                Resource.entries.filter { it != r && (g.bank[it] ?: 0) > 0 }.forEach { add(BankTrade(r, it)) }
            }
            if (l.roll) add(Roll)
            if (l.buyCard) add(BuyCard)
            if (l.startBuild) add(StartBuild)
        }
        // Prioriza sumar puntos para que las partidas terminen.
        return all.filter { it is BuildLighthouse || it is BuildShelter }.randomOrNull(rnd)
            ?: all.randomOrNull(rnd) ?: EndTurn
    }

    private fun invariants(g: GameState) {
        for (r in Resource.entries) assertEquals(19, (g.bank[r] ?: 0) + g.players.sumOf { it.hand[r] ?: 0 }, "C4 $r")
        assertTrue(g.bank.values.all { it >= 0 } && g.players.all { p -> p.hand.values.all { it > 0 } })
        for (p in 0..3) {
            assertTrue(g.pieces(p, BuildingKind.SHELTER) <= 5 && g.pieces(p, BuildingKind.LIGHTHOUSE) <= 4)
            assertTrue(g.walkways.values.count { it == p } <= 15)
        }
        assertTrue(g.buildings.keys.none { v -> g.board.neighbors(v).any { it in g.buildings } }, "B6")
    }

    private fun play(seeds: IntRange) {
        var finished = 0
        for (seed in seeds) {
            val rnd = Random(seed)
            var g = GameEngine.newGame(NAMES, seed.toLong())
            var steps = 0
            while (g.winner == null && steps++ < 6000) {
                val p = g.pendingDiscards.keys.firstOrNull() ?: g.active
                g = g.ok(p, choose(g, p, rnd))
                invariants(g)
            }
            if (g.winner != null) { finished++; assertEquals(g.active, g.winner); assertTrue(g.publicPoints(g.active) >= 10) }
        }
        assertTrue(finished >= seeds.count() * 9 / 10, "Solo terminaron $finished de ${seeds.count()}")
    }

    @Test fun `partidas al azar A`() = play(1..100)
    @Test fun `partidas al azar B`() = play(101..200)
}
