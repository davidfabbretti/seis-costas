package ar.seiscostas.engine

import ar.seiscostas.protocol.*
import kotlin.test.*

class TradeTest {
    private val g = game(Phase.TRADE).hand(0, res(R to 4)).hand(1, res(S to 2)).hand(2, res(S to 1)).hand(3, res(K to 1))

    @Test fun `M1 siempre participa el jugador activo`() {
        g.refused(1, OfferCreate(2, res(S to 1), res(K to 1)), "ACTIVE_PLAYER_REQUIRED", "M1")
        val o = g.ok(1, OfferCreate(null, res(S to 1), res(R to 1)))
        assertEquals(0, o.offers.single().to)
        o.refused(2, OfferAccept(1), "NOT_ADDRESSED_TO_YOU", "M1")
        val t = o.ok(0, OfferAccept(1))
        assertEquals(res(R to 3, S to 1), t.players[0].hand)
        assertEquals(res(R to 1, S to 1), t.players[1].hand)
        assertTrue(t.offers.isEmpty())
    }

    @Test fun `oferta a la mesa la cierra la primera aceptación válida`() {
        val o = g.ok(0, OfferCreate(null, res(R to 1), res(S to 1)))
        o.refused(0, OfferCreate(null, res(R to 1), res(K to 1)), "OFFER_ALREADY_OPEN")
        o.refused(0, OfferAccept(1), "NOT_ADDRESSED_TO_YOU", "M1")
        o.refused(3, OfferAccept(1), "INSUFFICIENT_RESOURCES")
        val t = o.ok(2, OfferAccept(1))
        t.refused(1, OfferAccept(1), "OFFER_UNAVAILABLE")
    }

    @Test fun `rechazar, cancelar y caducar`() {
        val o = g.ok(0, OfferCreate(null, res(R to 1), res(S to 1)))
        val two = o.ok(1, OfferReject(1)).ok(2, OfferReject(1))
        assertEquals(setOf(1, 2), two.offers.single().rejectedBy)
        assertTrue(two.ok(3, OfferReject(1)).offers.isEmpty())
        o.refused(1, OfferCancel(1), "NOT_YOUR_OFFER")
        assertTrue(o.ok(0, OfferCancel(1)).offers.isEmpty())
        assertTrue(o.ok(0, StartBuild).offers.isEmpty())
    }

    @Test fun `si el oferente ya no tiene lo ofrecido no se concreta`() {
        val o = g.ok(0, OfferCreate(null, res(R to 1), res(S to 1))).ok(0, BankTrade(R, K))
        o.refused(1, OfferAccept(1), "OFFER_UNAVAILABLE")
    }

    @Test fun `X8 X10 ambos lados con recursos distintos`() {
        g.refused(0, OfferCreate(null, res(R to 1), res()), "EMPTY_SIDE", "X8")
        g.refused(0, OfferCreate(null, res(), res(S to 1)), "EMPTY_SIDE", "X8")
        g.refused(0, OfferCreate(null, res(R to 1), res(S to -1)), "EMPTY_SIDE", "X8")
        g.refused(0, OfferCreate(null, res(R to 2), res(R to 1)), "SAME_RESOURCE", "X10")
    }

    @Test fun `M2 M3 banco y puertos`() {
        assertEquals(res(S to 1), g.ok(0, BankTrade(R, S)).players[0].hand)
        val any = B.edges[g.ports.first { it.resource == null }.edgeId].a
        val own = B.edges[g.ports.first { it.resource == R }.edgeId].b
        assertEquals(res(R to 1, S to 1), g.shelter(0, any).ok(0, BankTrade(R, S)).players[0].hand)
        assertEquals(res(R to 2, S to 1), g.lighthouse(0, own).ok(0, BankTrade(R, S)).players[0].hand)
        assertEquals(4, g.shelter(1, any).bankRate(0, R))
        g.hand(0, res(R to 3)).refused(0, BankTrade(R, S), "INSUFFICIENT_RESOURCES")
    }
}
