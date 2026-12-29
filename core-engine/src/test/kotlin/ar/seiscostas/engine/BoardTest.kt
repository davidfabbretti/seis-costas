package ar.seiscostas.engine

import kotlin.test.*

class BoardTest {
    @Test fun `el radio define el tamaño`() {
        assertEquals(listOf(19, 54, 72, 30), B.run { listOf(hexes.size, vertices.size, edges.size, coast.size) })
        assertEquals(37, Board.of(3).hexes.size)
        assertEquals(37, GameEngine.newGame(NAMES, 1, radius = 3).tiles.size)
    }

    @Test fun `C1 C2 terrenos y fichas`() = repeat(50) { seed ->
        val t = GameEngine.newGame(NAMES, seed.toLong()).tiles
        assertEquals(mapOf(R to 4, S to 4, K to 4, C to 3, L to 3, null to 1), t.groupingBy { it.resource }.eachCount())
        assertEquals(listOf(2, 3, 3, 4, 4, 5, 5, 6, 6, 8, 8, 9, 9, 10, 10, 11, 11, 12), t.mapNotNull { it.number }.sorted())
        assertNull(t.single { it.resource == null }.number)
    }

    @Test fun `X2 sin 6 y 8 vecinos y Bruma en el Bajío`() = repeat(200) { seed ->
        val g = GameEngine.newGame(NAMES, seed.toLong())
        val hot = g.tiles.indices.filter { g.tiles[it].number in listOf(6, 8) }
        assertTrue(hot.none { h -> B.hexNeighbors[h].any { it in hot } })
        assertNull(g.tiles[g.mist].resource)
    }

    @Test fun `C3 X9 puertos en posiciones fijas con tipos sorteados`() {
        val games = (1L..20).map { GameEngine.newGame(NAMES, it) }
        val fixed = listOf(0, 4, 7, 10, 13, 17, 20, 23, 27).map { B.coast[it] }
        games.forEach { g ->
            assertEquals(fixed, g.ports.map { it.edgeId })
            assertEquals(4, g.ports.count { it.resource == null })
            assertEquals(5, g.ports.mapNotNull { it.resource }.distinct().size)
        }
        assertTrue(games.map { g -> g.ports.map { it.resource } }.distinct().size > 1)
        val ends = fixed.flatMap { listOf(B.edges[it].a, B.edges[it].b) }
        assertEquals(18, ends.distinct().size)
    }

    @Test fun `C4 C5 X3 banco y mazo`() {
        val g = GameEngine.newGame(NAMES, 1)
        assertTrue(g.bank.values.all { it == 19 } && g.bank.size == 5)
        assertEquals(listOf(14, 2, 2, 2, 5), Rules.DECK.values.toList())
        assertEquals(Rules.DECK, g.deck.groupingBy { it.kind }.eachCount())
    }

    @Test fun `X7 primer jugador sorteado`() =
        assertEquals(setOf(0, 1, 2, 3), (1L..60).map { GameEngine.newGame(NAMES, it).first }.toSet())
}
