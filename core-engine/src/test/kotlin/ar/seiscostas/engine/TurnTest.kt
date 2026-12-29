package ar.seiscostas.engine

import ar.seiscostas.protocol.*
import kotlin.test.*

class TurnTest {
    @Test fun `P1 P2 X1 preparación de ida y vuelta`() {
        var g = GameEngine.newGame(NAMES, 7)
        val order = mutableListOf<PlayerId>()
        val f = g.first
        while (g.turn == 0) {
            val p = g.active
            order += p
            val v = g.legalActions(p).shelters.first()
            g.refused((p + 1) % 4, PlaceShelter(v), "NOT_YOUR_TURN", "T1")
            val before = g.players[p].hand.total
            g = g.ok(p, PlaceShelter(v))
            val expected = if (order.size > 4) B.hexesOf[v].count { g.tiles[it].resource != null } else 0
            assertEquals(before + expected, g.players[p].hand.total)
            g.refused(p, PlaceWalkway(B.edges.first { it.a != v && it.b != v && it.id !in g.walkways }.id), "NOT_CONNECTED", "P1")
            g = g.ok(p, PlaceWalkway(g.legalActions(p).walkways.first()))
        }
        val go = List(4) { (f + it) % 4 }
        assertEquals(go + go.reversed(), order)
        assertEquals(f to Phase.PRE_ROLL, g.active to g.phase)
        (0..3).forEach { p ->
            assertEquals(2, g.pieces(p, BuildingKind.SHELTER)); assertEquals(2, g.walkways.values.count { it == p })
        }
    }

    @Test fun `T1 orden del turno`() {
        val g = game(Phase.PRE_ROLL).hand(0, res(R to 4))
        g.refused(0, BankTrade(R, S), "WRONG_PHASE", "T1")
        g.refused(0, EndTurn, "WRONG_PHASE", "T1")
        val t = g.copy(phase = Phase.TRADE)
        t.refused(0, Roll, "WRONG_PHASE", "T1")
        t.refused(0, BuyCard, "WRONG_PHASE", "T1")
        val b = t.ok(0, StartBuild)
        b.refused(0, BankTrade(R, S), "WRONG_PHASE", "T1")
        val n = b.ok(0, EndTurn)
        assertEquals(listOf(1, 6, Phase.PRE_ROLL), listOf(n.active, n.turn, n.phase))
    }

    @Test fun `T2 carta antes de tirar`() {
        val g = game(Phase.PRE_ROLL).cards(0, CardKind.LOOKOUT)
        val m = g.ok(0, PlayCard(100))
        assertEquals(Phase.MOVE_MIST, m.phase)
        assertEquals(Phase.PRE_ROLL, m.ok(0, MoveMist((g.mist + 1) % 19)).phase)
    }

    private fun producer() = game().let { g -> g.tiles.indices.first { g.tiles[it].resource != null } }

    @Test fun `R1 R2 producen todos, uno por refugio y dos por faro`() {
        val g0 = game(); val h = producer(); val t = g0.tiles[h]
        val solo = g0.copy(tiles = g0.tiles.mapIndexed { i, x -> if (i == h) x else Tile(null, null) })
        val vs = B.hexes[h].vertices
        val g = solo.shelter(0, vs[0]).lighthouse(1, vs[2]).rolling { it == t.number }
        assertEquals(res(t.resource!! to 1), g.players[0].hand)
        assertEquals(res(t.resource to 2), g.players[1].hand)
        assertEquals(16, g.bank.getValue(t.resource))
    }

    @Test fun `R3 la Bruma frena la producción`() {
        val g0 = game(); val h = producer()
        val g = g0.copy(tiles = g0.tiles.mapIndexed { i, x -> if (i == h) x else Tile(null, null) }, mist = h)
            .shelter(0, B.hexes[h].vertices[0]).rolling { it == g0.tiles[h].number }
        assertEquals(0, g.players[0].hand.total)
    }

    @Test fun `X4 banco insuficiente`() {
        val g0 = game(); val h = producer(); val r = g0.tiles[h].resource!!; val vs = B.hexes[h].vertices
        val base = g0.copy(tiles = g0.tiles.mapIndexed { i, x -> if (i == h) x else Tile(null, null) }).hand(3, res(r to 18))
        val one = base.lighthouse(0, vs[0]).rolling { it == g0.tiles[h].number }
        assertEquals(1, one.players[0].hand.total)
        val two = base.shelter(0, vs[0]).shelter(1, vs[2]).rolling { it == g0.tiles[h].number }
        assertEquals(listOf(0, 0, 1), listOf(two.players[0].hand.total, two.players[1].hand.total, two.bank.getValue(r)))
    }

    @Test fun `L1 L2 descarte simultáneo de la mitad hacia abajo`() {
        val g = game().hand(0, res(R to 7)).hand(1, res(S to 9)).hand(2, res(K to 8)).rolling { it == 7 }
        assertEquals(Phase.DISCARD to mapOf(1 to 4, 2 to 4), g.phase to g.pendingDiscards)
        g.refused(0, Discard(res(R to 3)), "NOTHING_TO_DISCARD", "L2")
        g.refused(1, Discard(res(S to 3)), "BAD_AMOUNT", "L2")
        g.refused(1, Discard(res(S to 5, K to -1)), "BAD_AMOUNT", "L2")
        g.refused(1, Discard(res(K to 4)), "INSUFFICIENT_RESOURCES")
        val d = g.ok(2, Discard(res(K to 4)))
        assertEquals(Phase.DISCARD, d.phase)
        val e = d.ok(1, Discard(res(S to 4)))
        assertEquals(Phase.MOVE_MIST to 5, e.phase to e.players[1].hand.total)
    }

    @Test fun `L3 L4 L5 mover la Bruma y robar`() {
        val h = (game().mist + 1) % 19; val vs = B.hexes[h].vertices
        val g = game().shelter(1, vs[0]).shelter(2, vs[2]).shelter(3, vs[4]).hand(1, res(S to 1)).hand(2, res(K to 2)).rolling { it == 7 }
        assertEquals(Phase.MOVE_MIST, g.phase)
        g.refused(0, MoveMist(g.mist), "SAME_HEX", "L3")
        val m = g.ok(0, MoveMist(h))
        assertEquals(listOf(1, 2), m.legalActions(0).stealTargets) // al 3 no se le puede sacar nada
        m.refused(0, Steal(3), "BAD_TARGET", "L4")
        val s = m.ok(0, Steal(2))
        assertEquals(listOf(Phase.TRADE, res(K to 1), 1), listOf(s.phase, s.players[0].hand, s.players[2].hand.total))
        assertEquals(Phase.TRADE to 0, m.ok(0, Steal(null)).let { it.phase to it.players[0].hand.total })
    }
}
