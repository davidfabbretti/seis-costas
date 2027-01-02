package ar.seiscostas.engine

import ar.seiscostas.protocol.*
import kotlinx.serialization.json.Json
import kotlin.test.*

class CardsTest {
    @Test fun `D2 X5 una por turno y no la recién comprada`() {
        game().cards(0, CardKind.LOOKOUT, bought = 5).refused(0, PlayCard(100), "BOUGHT_THIS_TURN", "D2")
        val g = game().cards(0, CardKind.SEA_TOLL, CardKind.SEA_TOLL).ok(0, PlayCard(100, resource = R))
        g.refused(0, PlayCard(101, resource = R), "ONE_CARD_PER_TURN", "X5")
        assertFalse(g.ok(0, EndTurn).cardPlayed)
    }

    @Test fun `D3 V2 X12 Vigía y Guardia costera, que pasa a quien supera al dueño`() {
        fun GameState.lookouts(p: Int, n: Int) = copy(players = players.map { if (it.id == p) it.copy(lookoutsPlayed = n) else it })
        val g = game().cards(0, CardKind.LOOKOUT).hand(1, res(R to 9))
        val a = g.ok(0, PlayCard(100))
        assertEquals(listOf(Phase.MOVE_MIST, 1, null, emptyMap<Int, Int>()), listOf(a.phase, a.players[0].lookoutsPlayed, a.guardOwner, a.pendingDiscards))
        assertEquals(0, g.lookouts(0, 2).ok(0, PlayCard(100)).guardOwner)
        assertEquals(1, g.lookouts(0, 2).lookouts(1, 3).copy(guardOwner = 1).ok(0, PlayCard(100)).guardOwner)
        // Empatar no alcanza: hace falta superar al dueño.
        assertEquals(1, g.lookouts(0, 3).lookouts(1, 4).copy(guardOwner = 1).ok(0, PlayCard(100)).guardOwner)
        val before = g.lookouts(0, 3).lookouts(1, 3).copy(guardOwner = 1)
        val stolen = before.ok(0, PlayCard(100))
        assertEquals(0, stolen.guardOwner)
        assertEquals(listOf(2, -2), listOf(0, 1).map { stolen.publicPoints(it) - before.publicPoints(it) })
        assertEquals(listOf(0 to 4), stolen.log.map { it.entry }.filter { it.kind == "COAST_GUARD" }.map { it.actor to it.amount })
        // El dueño que juega otro Vigía la conserva, sin anunciarla de nuevo.
        val kept = g.lookouts(0, 3).copy(guardOwner = 0).ok(0, PlayCard(100))
        assertEquals(0 to 0, kept.guardOwner to kept.log.count { it.entry.kind == "COAST_GUARD" })
    }

    @Test fun `D4 X3 Naufragio y Tributo`() {
        val g = game().cards(0, CardKind.SALVAGE).hand(1, res(S to 19))
        g.refused(0, PlayCard(100, res(R to 3)), "BAD_AMOUNT", "X3")
        g.refused(0, PlayCard(100, res(S to 1, R to 1)), "BANK_EMPTY", "X3")
        val n = g.ok(0, PlayCard(100, res(R to 1, K to 1)))
        assertEquals(res(R to 1, K to 1), n.players[0].hand)
        assertTrue(n.players[0].cards.isEmpty() && n.deck.none { it.id == 100 })
        val t = game().cards(0, CardKind.SEA_TOLL).hand(1, res(S to 2)).hand(2, res(S to 1, R to 1)).ok(0, PlayCard(100, resource = S))
        assertEquals(listOf(3, 0, 1), t.players.take(3).map { it.hand.total })
    }

    @Test fun `X3 X11 Marea baja`() {
        val g = game().cards(0, CardKind.LOW_TIDE)
        g.refused(0, PlayCard(100), "NO_PLACE", "X11")
        val p = g.shelter(0, RING[0]).ok(0, PlayCard(100))
        p.refused(0, EndTurn, "PLACE_FREE_WALKWAY", "X11")
        val two = p.ok(0, BuildWalkway(RING_EDGES[0])).ok(0, BuildWalkway(RING_EDGES[1]))
        assertEquals(0 to 0, two.freeWalkways to two.players[0].hand.total)
        two.ok(0, EndTurn)
        val used = B.edges.map { it.id }.filter { it !in RING_EDGES }.take(14).toIntArray()
        val last = g.shelter(0, RING[0]).walkway(0, *used).ok(0, PlayCard(100)).ok(0, BuildWalkway(RING_EDGES[0]))
        assertEquals(0, last.freeWalkways)
    }

    private val eight = listOf(0, 1, 2, 3).fold(game()) { s, i -> s.lighthouse(0, B.vertices[i * 9].id) }

    @Test fun `D5 V3 Leyendas ocultas hasta ganar`() {
        val nine = eight.cards(0, CardKind.LEGEND)
        nine.refused(0, PlayCard(100), "NOT_PLAYABLE", "D5")
        assertEquals(8 to 9, nine.publicPoints(0) to nine.totalPoints(0))
        val buy = nine.hand(0, Rules.CARD).copy(deck = listOf(Card(7, CardKind.LEGEND)))
        val win = buy.ok(0, BuyCard) // la única excepción a D2
        assertEquals(Phase.GAME_OVER to 0, win.phase to win.winner)
        assertEquals(10, win.publicPoints(0))
        win.refused(0, EndTurn, "GAME_OVER", "V3")
    }

    @Test fun `V3 se gana solo en el turno propio, también al comenzarlo`() {
        val g = eight.copy(guardOwner = 0, active = 3)
        val passed = g.copy(active = 2).ok(2, EndTurn)
        assertNull(passed.winner)
        assertEquals(0, g.ok(3, EndTurn).winner)
    }

    @Test fun `las vistas no filtran datos ajenos`() {
        val h = (game().mist + 1) % 19
        val g = game(Phase.MOVE_MIST).shelter(1, B.hexes[h].vertices[0]).hand(1, res(L to 1)).cards(1, CardKind.LEGEND)
            .ok(0, MoveMist(h)).ok(0, Steal(1))
        fun steal(v: PublicTvState) = v.log.single { it.kind == "STEAL" }.resources
        assertTrue(steal(g.toPublicTvState()).isEmpty())
        assertTrue(steal(g.toPrivatePlayerState(2).publicState).isEmpty())
        assertEquals(res(L to 1), steal(g.toPrivatePlayerState(0).publicState))
        assertEquals(res(L to 1), steal(g.toPrivatePlayerState(1).publicState))
        listOf(ProtocolJson.encodeToString<GameView>(g.toPublicTvState()), ProtocolJson.encodeToString<GameView>(g.toPrivatePlayerState(2))).forEach {
            assertFalse("LEGEND" in it || "rng" in it || "\"deck\"" in it)
        }
        assertEquals(1 to 0, g.toPublicTvState().players[1].run { cardCount to publicPoints - 1 })
    }

    @Test fun `el estado guardado sigue con el mismo azar`() {
        val g = game(Phase.PRE_ROLL)
        val copy = Json.decodeFromString<GameState>(Json.encodeToString(g))
        assertEquals(g, copy)
        assertEquals(g.ok(0, Roll), copy.ok(0, Roll))
    }
}
