package ar.seiscostas.engine

import ar.seiscostas.protocol.*
import kotlin.test.*

class BuildTest {
    private val rich = res(R to 5, C to 5, S to 5, K to 5, L to 5)
    private val g = game().hand(0, rich).shelter(0, RING[0])

    @Test fun `B1 B5 B8 pasarela`() {
        val n = g.ok(0, BuildWalkway(RING_EDGES[0]))
        assertEquals(res(R to 4, C to 4, S to 5, K to 5, L to 5), n.players[0].hand)
        assertEquals(15, n.bank.getValue(R))
        n.refused(0, BuildWalkway(RING_EDGES[0]), "OCCUPIED", "B5")
        n.refused(0, BuildWalkway(RING_EDGES[3]), "NOT_CONNECTED", "B5")
        n.ok(0, BuildWalkway(RING_EDGES[1]))
        n.shelter(1, RING[1]).refused(0, BuildWalkway(RING_EDGES[1]), "NOT_CONNECTED", "B5")
        g.hand(0, res(R to 1)).refused(0, BuildWalkway(RING_EDGES[0]), "INSUFFICIENT_RESOURCES")
    }

    @Test fun `B2 B6 refugio`() {
        val w = g.walkway(0, RING_EDGES[0], RING_EDGES[1])
        w.refused(0, BuildShelter(RING[1]), "TOO_CLOSE", "B6")
        w.refused(0, BuildShelter(RING[0]), "OCCUPIED", "B6")
        w.refused(0, BuildShelter(RING[4]), "NOT_CONNECTED", "B6")
        w.shelter(1, RING[3]).refused(0, BuildShelter(RING[2]), "TOO_CLOSE", "B6")
        val n = w.ok(0, BuildShelter(RING[2]))
        assertEquals(res(R to 4, C to 4, S to 4, K to 4, L to 5), n.players[0].hand)
        assertEquals(2, n.publicPoints(0))
    }

    @Test fun `B3 B7 faro reemplaza un refugio propio`() {
        val s = g.shelter(1, RING[2])
        s.refused(0, BuildLighthouse(RING[2]), "NEEDS_OWN_SHELTER", "B7")
        s.refused(0, BuildLighthouse(RING[4]), "NEEDS_OWN_SHELTER", "B7")
        val n = g.ok(0, BuildLighthouse(RING[0]))
        assertEquals(res(R to 5, C to 5, S to 5, K to 3, L to 2), n.players[0].hand)
        assertEquals(listOf(0, 1, 2), listOf(n.pieces(0, BuildingKind.SHELTER), n.pieces(0, BuildingKind.LIGHTHOUSE), n.publicPoints(0)))
        n.refused(0, BuildLighthouse(RING[0]), "NEEDS_OWN_SHELTER", "B7")
    }

    @Test fun `C6 reserva de piezas`() {
        val spare = B.vertices.map { it.id }.filter { it !in RING }
        val five = spare.take(4).fold(g) { s, v -> s.shelter(0, v) }
        val site = five.board.vertices.first { v -> five.isOpenSite(v.id) }.id
        five.walkway(0, B.edgesOf[site][0].id).refused(0, BuildShelter(site), "NO_PIECES", "C6")
        spare.take(4).fold(g) { s, v -> s.lighthouse(0, v) }.refused(0, BuildLighthouse(RING[0]), "NO_PIECES", "C6")
        val roads = B.edges.map { it.id }.filter { it != RING_EDGES[0] }.take(15).toIntArray()
        g.walkway(0, *roads).refused(0, BuildWalkway(RING_EDGES[0]), "NO_PIECES", "C6")
    }

    @Test fun `B4 D1 comprar la carta superior del mazo`() {
        val top = g.deck.first()
        val n = g.ok(0, BuyCard)
        assertEquals(listOf(top.copy(boughtOnTurn = 5)), n.players[0].cards)
        assertEquals(res(R to 5, C to 5, S to 4, K to 4, L to 4), n.players[0].hand)
        g.copy(deck = emptyList()).refused(0, BuyCard, "DECK_EMPTY", "C5")
    }

    @Test fun `V1 mide sin bifurcaciones y una construcción ajena corta`() {
        val five = game().walkway(0, *RING_EDGES.take(5).toIntArray())
        assertEquals(5, five.crossingLength(0))
        assertEquals(6, five.walkway(0, RING_EDGES[5]).crossingLength(0))
        assertEquals(5, five.walkway(0, outward(2).id).crossingLength(0))
        assertEquals(3, five.shelter(1, RING[2]).crossingLength(0))
        assertEquals(5, five.shelter(0, RING[2]).crossingLength(0))
    }

    @Test fun `V1 se otorga con cinco y pasa solo a quien la supere`() {
        val four = g.walkway(0, *RING_EDGES.take(4).toIntArray())
        assertNull(four.crossingOwner)
        assertEquals(0, four.ok(0, BuildWalkway(RING_EDGES[4])).crossingOwner)
        assertEquals(4, four.toPublicTvState().players[0].crossingLength)
        assertEquals(1, four.copy(crossingOwner = 1).walkway(1, *path(5)).ok(0, BuildWalkway(RING_EDGES[4])).crossingOwner)
        val six = four.copy(crossingOwner = 1).walkway(1, *path(5)).walkway(0, RING_EDGES[4])
        assertEquals(0, six.ok(0, BuildWalkway(RING_EDGES[5])).crossingOwner)
    }

    /** Camino costero de [n] aristas a partir de la posición [from]. */
    private fun path(n: Int, from: Int = 0) = IntArray(n) { B.coast[from + it] }

    /** El asiento 0 corta la travesía del 1 construyendo un refugio en el medio. */
    private fun cut(own: Int, vararg others: Pair<PlayerId, Int>): GameState {
        val line = path(own)
        val shared = { i: Int -> B.edges[line[i]].let { e -> listOf(e.a, e.b) }.first { v -> B.edgesOf[v].any { it.id == line[i + 1] } } }
        val i = (own / 2 - 1 until own - 1).first { B.edgesOf[shared(it)].size == 3 }
        val v = shared(i)
        var s = game().hand(0, rich).copy(crossingOwner = 1).walkway(1, *line)
            .walkway(0, B.edgesOf[v].first { it.id !in B.coast }.id)
        others.forEachIndexed { k, (p, n) -> s = s.walkway(p, *path(n, 12 + 9 * k)) }
        return s.ok(0, BuildShelter(v))
    }

    @Test fun `X6 al cortarse la travesía`() {
        assertNull(cut(6).crossingOwner)
        assertEquals(2, cut(6, 2 to 5).crossingOwner)
        assertNull(cut(6, 2 to 5, 3 to 5).crossingOwner)
        val kept = cut(10, 2 to 5) // sigue empatando en el máximo
        assertTrue(kept.crossingLength(1) in 5..9)
        assertEquals(1, kept.crossingOwner)
    }
}
