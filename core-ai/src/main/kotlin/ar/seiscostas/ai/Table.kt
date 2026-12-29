package ar.seiscostas.ai

import ar.seiscostas.engine.Rules
import ar.seiscostas.protocol.*
import kotlin.math.abs
import kotlin.math.hypot

/** Lectura de la mesa desde un asiento. Solo usa lo que ese jugador puede ver. */
internal class Table(val view: PrivatePlayerState, private val profile: Profile) {
    val pub = view.publicState
    val me = view.playerId
    private val b = pub.board
    private val edgesOf: Map<Int, List<EdgeView>> by lazy {
        b.edges.flatMap { listOf(it.a to it, it.b to it) }.groupBy({ it.first }, { it.second })
    }
    private fun EdgeView.other(v: Int) = if (a == v) b else a
    private fun cornersOf(h: HexView) = b.vertices.filter { hypot(it.x - h.x, it.y - h.y) < 1.01 }
    private fun hexesAt(v: Int) = b.vertices[v].let { p -> b.hexes.filter { hypot(p.x - it.x, p.y - it.y) < 1.01 } }
    private fun pips(h: HexView) = h.number?.let { 6 - abs(7 - it) } ?: 0
    private val mine = b.vertices.filter { it.owner == me }

    private val income: Map<Resource, Int> by lazy {
        mine.flatMap { v -> hexesAt(v.id).filter { it.resource != null }.map { it.resource!! to pips(it) * weight(v) } }
            .groupBy({ it.first }, { it.second }).mapValues { it.value.sum() }
    }
    private fun weight(v: VertexView) = if (v.building == BuildingKind.LIGHTHOUSE) 2 else 1

    private val siteValues = HashMap<Int, Double>()
    fun siteValue(v: Int): Double = siteValues.getOrPut(v) {
        val hexes = hexesAt(v).filter { it.resource != null }
        val fresh = hexes.map { it.resource!! }.distinct().count { (income[it] ?: 0) == 0 }
        val port = b.ports.any { p -> b.edges[p.edgeId].let { it.a == v || it.b == v } }
        hexes.sumOf { pips(it) } + 1.5 * fresh + if (port) profile.portValue else 0.0
    }

    private fun isOpen(v: Int) = b.vertices[v].owner == null && edgesOf.getValue(v).all { b.vertices[it.other(v)].owner == null }
    private fun count(k: BuildingKind) = mine.count { it.building == k }
    private val walkwaysLeft = Rules.MAX_WALKWAYS - b.edges.count { it.owner == me }

    /** Mejor sitio donde ya se puede fundar un refugio. */
    val openSiteNow: Int? by lazy {
        b.vertices.map { it.id }.filter { v -> isOpen(v) && edgesOf.getValue(v).any { it.owner == me } }.maxByOrNull(::siteValue)
    }

    /** Primera arista y largo del camino hacia el mejor sitio alcanzable. */
    val route: Pair<Int, Int>? by lazy {
        if (count(BuildingKind.SHELTER) >= Rules.MAX_SHELTERS) return@lazy null
        val starts = (if (pub.phase == Phase.SETUP_WALKWAY) view.legal.walkways.flatMap { listOf(b.edges[it].a, b.edges[it].b) }
            .groupingBy { it }.eachCount().maxBy { it.value }.key.let(::listOf)
        else mine.map { it.id } + b.edges.filter { it.owner == me }.flatMap { listOf(it.a, it.b) }).distinct()
            .filter { b.vertices[it].owner.let { o -> o == null || o == me } }
        val first = starts.associateWith { -1 to 0 }.toMutableMap()
        val queue = ArrayDeque(starts)
        while (queue.isNotEmpty()) {
            val v = queue.removeFirst()
            val (edge, d) = first.getValue(v)
            if (d >= minOf(4, walkwaysLeft)) continue
            for (e in edgesOf.getValue(v)) {
                val o = e.other(v)
                if (e.owner != null || o in first || b.vertices[o].owner.let { it != null && it != me }) continue
                first[o] = (if (edge < 0) e.id else edge) to d + 1
                queue += o
            }
        }
        first.filter { (v, p) -> p.second > 0 && isOpen(v) }
            .maxByOrNull { (v, p) -> siteValue(v) - 2.5 * p.second }?.value
    }

    fun bestWalkway(): Int = route?.first?.takeIf { it in view.legal.walkways } ?: view.legal.walkways.first()

    // --- Economía

    private fun missing(cost: Resources, hand: Resources = view.hand) = cost.entries.sumOf { (r, n) -> maxOf(0, n - (hand[r] ?: 0)) }

    val goal: Resources by lazy {
        buildList {
            if (count(BuildingKind.SHELTER) > 0 && count(BuildingKind.LIGHTHOUSE) < Rules.MAX_LIGHTHOUSES) add(Rules.LIGHTHOUSE to profile.lighthouse)
            if (count(BuildingKind.SHELTER) < Rules.MAX_SHELTERS) {
                if (openSiteNow != null) add(Rules.SHELTER to profile.shelter * 1.3)
                else if (route != null) add(Rules.WALKWAY to profile.shelter)
            }
            if (pub.deckCount > 0) add(Rules.CARD to profile.card)
        }.maxByOrNull { (cost, w) -> w / (1 + missing(cost)) }?.first ?: Rules.CARD
    }

    private fun spare(r: Resource) = (view.hand[r] ?: 0) - (goal[r] ?: 0)
    private fun needed(hand: Resources = view.hand) = goal.keys.filter { (hand[it] ?: 0) < goal.getValue(it) }
        .sortedBy { income[it] ?: 0 }

    fun leastUseful(n: Int): Resources {
        val hand = view.hand.toMutableMap()
        val out = mutableMapOf<Resource, Int>()
        repeat(n) {
            val r = hand.filterValues { it > 0 }.keys.maxBy { hand.getValue(it) - 2 * (goal[it] ?: 0) }
            hand[r] = hand.getValue(r) - 1
            out[r] = (out[r] ?: 0) + 1
        }
        return out
    }

    fun bankTrade(): BankTrade? {
        val want = needed().firstOrNull { (pub.bank[it] ?: 0) > 0 } ?: return null
        val give = view.legal.bankRates.entries.filter { (r, rate) -> r != want && spare(r) >= rate }
            .maxByOrNull { spare(it.key) - it.value } ?: return null
        return BankTrade(give.key, want)
    }

    fun proposal(): OfferCreate? {
        val want = needed().firstOrNull() ?: return null
        val give = Resource.entries.filter { it != want && spare(it) > 0 }.maxByOrNull(::spare) ?: return null
        return OfferCreate(null, mapOf(give to minOf(profile.generosity, spare(give))), mapOf(want to 1))
    }

    /** Responde ofertas ajenas pendientes. */
    fun answer(): PlayerAction? {
        val o = pub.offers.firstOrNull { it.from != me && (it.to == null || it.to == me) && me !in it.rejectedBy } ?: return null
        val canPay = o.want.all { (r, n) -> (view.hand[r] ?: 0) >= n }
        val after = Resource.entries.associateWith { (view.hand[it] ?: 0) - (o.want[it] ?: 0) + (o.give[it] ?: 0) }
        val gain = missing(goal) - missing(goal, after)
        val fair = gain > 0 || gain == 0 && o.give.values.sum() > o.want.values.sum()
        val rivalClose = pub.players[o.from].publicPoints >= Rules.POINTS_TO_WIN - 2
        return if (canPay && fair && !rivalClose) OfferAccept(o.id) else OfferReject(o.id)
    }

    // --- Cartas y Bruma

    fun card(k: CardKind): Int? = view.cards.firstOrNull { it.kind == k && it.playable }?.id

    fun lookoutIfBlocked(): PlayCard? =
        card(CardKind.LOOKOUT)?.takeIf { cornersOf(b.hexes[b.mistHexId]).any { it.owner == me } }?.let { PlayCard(it) }

    fun playEconomy(): PlayCard? {
        val need = needed().filter { (pub.bank[it] ?: 0) > 0 }
        if (missing(goal) in 1..2) card(CardKind.SALVAGE)?.let { id ->
            val pick = mutableMapOf<Resource, Int>()
            fun left(r: Resource) = (pub.bank[r] ?: 0) - (pick[r] ?: 0)
            need.forEach { r -> repeat(goal.getValue(r) - (view.hand[r] ?: 0)) { if (left(r) > 0 && pick.values.sum() < 2) pick[r] = (pick[r] ?: 0) + 1 } }
            while (pick.values.sum() < 2) (Resource.entries.maxBy(::left)).let { pick[it] = (pick[it] ?: 0) + 1 }
            return PlayCard(id, resources = pick)
        }
        val others = pub.players.filter { it.id != me }.sumOf { it.resourceCount }
        if (others >= 8) card(CardKind.SEA_TOLL)?.let { id -> needed().firstOrNull()?.let { return PlayCard(id, resource = it) } }
        return null
    }

    fun mistValue(h: Int): Double {
        val hex = b.hexes[h]
        return cornersOf(hex).filter { it.owner != null }.sumOf { v ->
            val w = pips(hex) * weight(v)
            if (v.owner == me) -3.0 * w else w * (1 + pub.players[v.owner!!].publicPoints / 4.0)
        }
    }
}
