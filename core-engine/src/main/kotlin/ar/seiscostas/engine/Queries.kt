package ar.seiscostas.engine

import ar.seiscostas.protocol.BuildingKind
import ar.seiscostas.protocol.CardKind
import ar.seiscostas.protocol.LegalActions
import ar.seiscostas.protocol.Phase
import ar.seiscostas.protocol.PlayerId
import ar.seiscostas.protocol.Resource
import ar.seiscostas.protocol.Resources

internal fun GameState.pieces(p: PlayerId, kind: BuildingKind) = buildings.values.count { it.owner == p && it.kind == kind }

/** B6: vértice libre y vecinos sin construcciones. */
internal fun GameState.isOpenSite(v: Int) = v !in buildings && board.neighbors(v).none { it in buildings }

/** B5: contacto con algo propio sin atravesar una construcción ajena. */
internal fun GameState.connectsWalkway(p: PlayerId, edgeId: Int): Boolean {
    val e = board.edges[edgeId]
    return listOf(e.a, e.b).any { v ->
        when (buildings[v]?.owner) {
            p -> true
            null -> board.edgesOf[v].any { walkways[it.id] == p }
            else -> false
        }
    }
}

internal fun GameState.openWalkways(p: PlayerId): List<Int> =
    if (walkways.values.count { it == p } >= Rules.MAX_WALKWAYS) emptyList()
    else board.edges.map { it.id }.filter { it !in walkways && connectsWalkway(p, it) }

/** M2 y M3. */
internal fun GameState.bankRate(p: PlayerId, r: Resource): Int {
    val mine = ports.filter { port ->
        val e = board.edges[port.edgeId]
        buildings[e.a]?.owner == p || buildings[e.b]?.owner == p
    }
    return when {
        mine.any { it.resource == r } -> 2
        mine.any { it.resource == null } -> 3
        else -> 4
    }
}

internal fun GameState.stealTargets(p: PlayerId): List<PlayerId> =
    board.hexes[mist].vertices.mapNotNull { buildings[it]?.owner }.distinct()
        .filter { it != p && players[it].hand.total > 0 }.sorted()

/** V1: camino más largo sin repetir pasarelas; una construcción ajena lo corta. */
internal fun GameState.crossingLength(p: PlayerId): Int {
    val mine = walkways.filterValues { it == p }.keys
    fun walk(v: Int, used: Set<Int>): Int {
        if (used.isNotEmpty() && buildings[v].let { it != null && it.owner != p }) return used.size
        return board.edgesOf[v].filter { it.id in mine && it.id !in used }
            .maxOfOrNull { walk(it.other(v), used + it.id) } ?: used.size
    }
    return mine.flatMap { listOf(board.edges[it].a, board.edges[it].b) }.distinct().maxOfOrNull { walk(it, emptySet()) } ?: 0
}

fun GameState.publicPoints(p: PlayerId): Int =
    pieces(p, BuildingKind.SHELTER) + 2 * pieces(p, BuildingKind.LIGHTHOUSE) +
        (if (crossingOwner == p) 2 else 0) + (if (guardOwner == p) 2 else 0) +
        players[p].cards.count { it.kind == CardKind.LEGEND && it.isRevealed }

fun GameState.totalPoints(p: PlayerId): Int =
    publicPoints(p) + players[p].cards.count { it.kind == CardKind.LEGEND && !it.isRevealed }

/** D2, X5, X3 y X11. */
internal fun GameState.isPlayable(p: PlayerId, c: Card): Boolean =
    p == active && phase in setOf(Phase.PRE_ROLL, Phase.TRADE, Phase.BUILD) && freeWalkways == 0 && !cardPlayed &&
        c.boughtOnTurn < turn && when (c.kind) {
            CardKind.LEGEND -> false
            CardKind.LOW_TIDE -> openWalkways(p).isNotEmpty()
            CardKind.SALVAGE -> bank.total >= 2
            else -> true
        }

fun GameState.legalActions(p: PlayerId): LegalActions {
    val hand = players[p].hand
    if (phase == Phase.TRADE && p != active) return LegalActions(offer = hand.total > 0 && offers.none { it.from == p })
    if (p != active) return LegalActions()
    if (freeWalkways > 0) return LegalActions(walkways = openWalkways(p))
    val cards = players[p].cards.filter { isPlayable(p, it) }.map { it.id }
    val vertices = board.vertices.map { it.id }
    return when (phase) {
        Phase.SETUP_SHELTER -> LegalActions(shelters = vertices.filter(::isOpenSite))
        Phase.SETUP_WALKWAY -> LegalActions(walkways = board.edgesOf[setupVertex!!].map { it.id }.filter { it !in walkways })
        Phase.PRE_ROLL -> LegalActions(roll = true, cards = cards)
        Phase.MOVE_MIST -> LegalActions(hexes = tiles.indices.filter { it != mist })
        Phase.STEAL -> LegalActions(stealTargets = stealTargets(p))
        Phase.TRADE -> LegalActions(
            cards = cards, startBuild = true, endTurn = true,
            offer = hand.total > 0 && offers.none { it.from == p },
            bankRates = Resource.entries.associateWith { bankRate(p, it) }.filter { (r, n) -> hand.count(r) >= n },
        )
        Phase.BUILD -> LegalActions(
            cards = cards, endTurn = true,
            walkways = if (hand.covers(Rules.WALKWAY)) openWalkways(p) else emptyList(),
            shelters = if (hand.covers(Rules.SHELTER) && pieces(p, BuildingKind.SHELTER) < Rules.MAX_SHELTERS) {
                vertices.filter { v -> isOpenSite(v) && board.edgesOf[v].any { walkways[it.id] == p } }
            } else emptyList(),
            lighthouses = if (hand.covers(Rules.LIGHTHOUSE) && pieces(p, BuildingKind.LIGHTHOUSE) < Rules.MAX_LIGHTHOUSES) {
                buildings.filterValues { it == Building(p, BuildingKind.SHELTER) }.keys.sorted()
            } else emptyList(),
            buyCard = deck.isNotEmpty() && hand.covers(Rules.CARD),
        )
        else -> LegalActions()
    }
}
