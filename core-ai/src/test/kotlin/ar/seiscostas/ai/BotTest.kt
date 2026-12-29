package ar.seiscostas.ai

import ar.seiscostas.engine.*
import ar.seiscostas.protocol.*
import java.util.stream.IntStream
import kotlin.test.*

class BotTest {
    private class Outcome(val winner: Profile?, val turns: Int, val trades: Int)

    /** Lanza un error ante la primera acción inválida. */
    private fun play(seed: Int): Outcome {
        val profiles = List(4) { Profile.entries[(seed + it) % 3] }
        val bots = profiles.map(::HeuristicBot)
        var g = GameEngine.newGame(List(4) { "Bot $it" }, seed.toLong())
        var trades = 0
        repeat(8000) {
            if (g.winner != null) return Outcome(profiles[g.winner!!], g.turn, trades)
            val order = listOf(1, 2, 3, 0).map { (g.active + it) % 4 }
            val (p, a) = order.firstNotNullOfOrNull { p -> bots[p].choose(g.toPrivatePlayerState(p))?.let { p to it } }
                ?: (g.active to assertNotNull(bots[g.active].choose(g.toPrivatePlayerState(g.active), waited = true), "Mesa trabada: semilla $seed, ${g.phase}"))
            when (val r = GameEngine.apply(g, p, a)) {
                is EngineResult.Ok -> { g = r.state; if (a is OfferAccept) trades++ }
                is EngineResult.Rejected -> fail("Semilla $seed, turno ${g.turn}: $a → ${r.code} ${r.ruleId}")
            }
        }
        return Outcome(null, g.turn, trades)
    }

    @Test fun `mil partidas terminan sin acciones inválidas`() {
        val all = IntStream.range(0, 1000).parallel().mapToObj(::play).toList()
        val turns = all.map { it.turns }.sorted()
        println("RESUMEN terminadas=${all.count { it.winner != null }} turnos p50=${turns[500]} p95=${turns[950]} max=${turns.last()} " +
            "trueques=${all.sumOf { it.trades }} ganadas=${all.groupingBy { it.winner }.eachCount()}")
        assertEquals(1000, all.count { it.winner != null })
        assertTrue(all.sumOf { it.trades } > 0)
    }

    @Test fun `no actúa fuera de su turno y espera respuesta a su oferta`() {
        val g = GameEngine.newGame(List(4) { "x" }, 3)
        val bot = HeuristicBot(Profile.COMMERCIAL)
        assertNull(bot.choose(g.toPrivatePlayerState((g.active + 1) % 4)))
        val open = g.copy(phase = Phase.TRADE, turn = 1, offers = listOf(
            Offer(1, g.active, null, mapOf(Resource.REED to 1), mapOf(Resource.SALT to 1))))
        assertNull(bot.choose(open.toPrivatePlayerState(g.active)))
        assertEquals(OfferCancel(1), bot.choose(open.toPrivatePlayerState(g.active), waited = true))
    }
}
