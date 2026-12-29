package ar.seiscostas.ai

import ar.seiscostas.engine.Rules
import ar.seiscostas.protocol.*

interface Bot {
    /** null: no hay nada que hacer o espera respuesta a su oferta. [waited]: esa espera ya venció. */
    fun choose(view: PrivatePlayerState, waited: Boolean = false): PlayerAction?
}

/** Pesos de cada estilo de juego. */
enum class Profile(
    val shelter: Double, val lighthouse: Double, val card: Double,
    val portValue: Double, val offers: Boolean, val generosity: Int,
) {
    EXPANSIVE(shelter = 1.5, lighthouse = 1.0, card = 0.7, portValue = 1.0, offers = true, generosity = 1),
    COMMERCIAL(shelter = 1.1, lighthouse = 1.2, card = 0.8, portValue = 3.0, offers = true, generosity = 2),
    DEFENSIVE(shelter = 1.0, lighthouse = 1.3, card = 1.1, portValue = 1.0, offers = false, generosity = 1),
}

class HeuristicBot(private val profile: Profile) : Bot {
    private var lastOfferTurn = -1

    override fun choose(view: PrivatePlayerState, waited: Boolean): PlayerAction? {
        val t = Table(view, profile)
        val pub = view.publicState
        if (view.mustDiscard > 0) return Discard(t.leastUseful(view.mustDiscard))
        if (pub.phase == Phase.TRADE) t.answer()?.let { return it }
        if (pub.activePlayerId != view.playerId) return null
        val l = view.legal
        if (pub.phase != Phase.SETUP_WALKWAY && pub.phase != Phase.BUILD && l.walkways.isNotEmpty()) return BuildWalkway(t.bestWalkway())
        return when (pub.phase) {
            Phase.SETUP_SHELTER -> PlaceShelter(l.shelters.maxBy(t::siteValue))
            Phase.SETUP_WALKWAY -> PlaceWalkway(t.bestWalkway())
            Phase.PRE_ROLL -> t.lookoutIfBlocked() ?: Roll
            Phase.MOVE_MIST -> MoveMist(l.hexes.maxBy(t::mistValue))
            Phase.STEAL -> Steal(l.stealTargets.maxBy { pub.players[it].publicPoints * 10 + pub.players[it].resourceCount })
            Phase.TRADE -> trade(t, waited)
            Phase.BUILD -> build(t)
            else -> null
        }
    }

    private fun trade(t: Table, waited: Boolean): PlayerAction? {
        val mine = t.pub.offers.find { it.from == t.me }
        if (mine != null) return if (waited) OfferCancel(mine.id) else null
        t.playEconomy()?.let { return it }
        if (profile.offers && t.view.legal.offer && lastOfferTurn != t.pub.turn) {
            t.proposal()?.let { lastOfferTurn = t.pub.turn; return it }
        }
        return t.bankTrade() ?: StartBuild
    }

    private fun build(t: Table): PlayerAction {
        val l = t.view.legal
        // Pasarelas gratis pendientes: es la única acción válida.
        if (l.walkways.isNotEmpty() && !l.endTurn) return BuildWalkway(t.bestWalkway())
        l.lighthouses.maxByOrNull(t::siteValue)?.let { return BuildLighthouse(it) }
        l.shelters.maxByOrNull(t::siteValue)?.let { return BuildShelter(it) }
        t.card(CardKind.LOW_TIDE)?.let { if (t.route != null) return PlayCard(it) }
        if (l.walkways.isNotEmpty() && t.route != null && t.openSiteNow == null) return BuildWalkway(t.bestWalkway())
        t.card(CardKind.LOOKOUT)?.let { return PlayCard(it) }
        if (l.buyCard && (t.goal == Rules.CARD || t.view.hand.values.sum() > Rules.HAND_LIMIT)) return BuyCard
        return EndTurn
    }
}
