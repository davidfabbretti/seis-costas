package ar.seiscostas.engine

import ar.seiscostas.protocol.*

sealed interface EngineResult {
    data class Ok(val state: GameState, val events: List<GameEvent>) : EngineResult
    data class Rejected(val code: String, val ruleId: String? = null) : EngineResult
}

/** Motor puro: mismo estado, actor y acción dan siempre el mismo resultado. */
object GameEngine {
    fun newGame(names: List<String>, seed: Long, radius: Int = 2): GameState {
        require(names.size == 4) { "Se juega con 4 asientos" }
        val rng = Rng(seed)
        val (tiles, ports, shoal) = rollMap(Board.of(radius), rng)
        val kinds = rng.shuffle(Rules.DECK.flatMap { (k, n) -> List(n) { k } })
        val first = rng.nextInt(names.size) // X7
        return GameState(
            radius = radius, tiles = tiles, ports = ports, mist = shoal,
            players = names.mapIndexed { i, n -> Player(i, n) },
            first = first, active = first,
            deck = kinds.mapIndexed { i, k -> Card(i, k) },
            rng = rng.state,
        )
    }

    /** X13: la mesa deja la partida sin terminar; nadie gana. */
    fun end(s: GameState): GameState =
        s.copy(phase = Phase.GAME_OVER, winner = null, offers = emptyList(), pendingDiscards = emptyMap(), freeWalkways = 0)

    fun apply(state: GameState, actor: PlayerId, action: PlayerAction): EngineResult = try {
        val t = Transition(state, actor)
        t.run(action)
        EngineResult.Ok(t.s.copy(rev = state.rev + 1, log = (t.s.log + t.events).takeLast(LOG_SIZE)), t.events)
    } catch (e: Refusal) {
        EngineResult.Rejected(e.code, e.ruleId)
    }

    private const val LOG_SIZE = 60
}

private class Refusal(val code: String, val ruleId: String?) : Exception(code, null, false, false)

private fun check(ok: Boolean, code: String, ruleId: String? = null) {
    if (!ok) throw Refusal(code, ruleId)
}

private class Transition(var s: GameState, private val me: PlayerId) {
    val events = mutableListOf<GameEvent>()

    private fun log(
        kind: String, target: PlayerId? = null, amount: Int? = null,
        res: Resources = emptyMap(), visibleTo: Set<PlayerId>? = null, actor: PlayerId = me,
    ) { events += GameEvent(LogEntry(s.turn, kind, actor, target, amount, res), visibleTo) }

    private fun player(p: PlayerId, f: (Player) -> Player) {
        s = s.copy(players = s.players.map { if (it.id == p) f(it) else it })
    }

    private fun take(p: PlayerId, r: Resources) { // banco → jugador
        s = s.copy(bank = s.bank.less(r)); player(p) { it.copy(hand = it.hand + r) }
    }

    private fun pay(p: PlayerId, r: Resources) { // B8: jugador → banco
        check(s.players[p].hand.covers(r), "INSUFFICIENT_RESOURCES")
        s = s.copy(bank = s.bank + r); player(p) { it.copy(hand = it.hand.less(r)) }
    }

    private fun move(from: PlayerId, to: PlayerId, r: Resources) {
        player(from) { it.copy(hand = it.hand.less(r)) }
        player(to) { it.copy(hand = it.hand + r) }
    }

    private fun phase(vararg p: Phase, rule: String? = "T1") = check(s.phase in p, "WRONG_PHASE", rule)
    private fun vertex(id: Int) = check(id in s.board.vertices.indices, "BAD_ID")
    private fun edge(id: Int) = check(id in s.board.edges.indices, "BAD_ID")

    fun run(a: PlayerAction) {
        check(me in s.players.indices, "BAD_ID")
        check(s.phase != Phase.GAME_OVER, "GAME_OVER", "V3")
        val anyone = a is Discard || a is OfferCreate || a is OfferAccept || a is OfferReject || a is OfferCancel
        check(anyone || me == s.active, "NOT_YOUR_TURN", "T1")
        check(s.freeWalkways == 0 || a is BuildWalkway, "PLACE_FREE_WALKWAY", "X11")
        when (a) {
            is PlaceShelter -> placeShelter(a.vertexId)
            is PlaceWalkway -> placeWalkway(a.edgeId)
            Roll -> roll()
            is Discard -> discard(a.resources)
            is MoveMist -> moveMist(a.hexId)
            is Steal -> steal(a.targetId)
            is BankTrade -> bankTrade(a)
            is OfferCreate -> offer(a)
            is OfferAccept -> accept(a.offerId)
            is OfferReject -> reject(a.offerId)
            is OfferCancel -> {
                phase(Phase.TRADE)
                check(find(a.offerId).from == me, "NOT_YOUR_OFFER")
                s = s.copy(offers = s.offers.filter { it.id != a.offerId })
            }
            StartBuild -> { phase(Phase.TRADE); s = s.copy(phase = Phase.BUILD, offers = emptyList()) }
            is BuildWalkway -> buildWalkway(a.edgeId)
            is BuildShelter -> buildShelter(a.vertexId)
            is BuildLighthouse -> buildLighthouse(a.vertexId)
            BuyCard -> buyCard()
            is PlayCard -> playCard(a)
            EndTurn -> endTurn()
        }
        checkVictory()
    }

    // --- Preparación: P1, P2, X1

    private fun placeShelter(v: Int) {
        phase(Phase.SETUP_SHELTER, rule = "P1"); vertex(v)
        check(v !in s.buildings, "OCCUPIED", "B6")
        check(s.isOpenSite(v), "TOO_CLOSE", "B6")
        s = s.copy(
            buildings = s.buildings + (v to Building(me, BuildingKind.SHELTER)),
            setupVertex = v, phase = Phase.SETUP_WALKWAY,
        )
        log("SHELTER")
        if (s.setupStep >= s.players.size) {
            val gain = s.board.hexesOf[v].mapNotNull { s.tiles[it].resource }.groupingBy { it }.eachCount()
            take(me, gain); log("GAIN", res = gain)
        }
    }

    private fun placeWalkway(e: Int) {
        phase(Phase.SETUP_WALKWAY, rule = "P1"); edge(e)
        check(e !in s.walkways, "OCCUPIED", "B5")
        check(s.board.edgesOf[s.setupVertex!!].any { it.id == e }, "NOT_CONNECTED", "P1")
        s = s.copy(walkways = s.walkways + (e to me), setupVertex = null)
        log("WALKWAY")
        val n = s.players.size
        val step = s.setupStep + 1
        s = if (step == 2 * n) s.copy(active = s.first, turn = 1, phase = Phase.PRE_ROLL)
        else {
            val offset = if (step < n) step else 2 * n - 1 - step
            s.copy(setupStep = step, active = (s.first + offset) % n, phase = Phase.SETUP_SHELTER)
        }
    }

    // --- Producción, siete y Bruma

    private fun random(bound: Int): Int {
        val r = Rng(s.rng)
        return r.nextInt(bound).also { s = s.copy(rng = r.state) }
    }

    private fun roll() {
        phase(Phase.PRE_ROLL)
        val dice = listOf(random(6) + 1, random(6) + 1)
        s = s.copy(dice = dice)
        log("ROLL", amount = dice.sum())
        if (dice.sum() != 7) { produce(dice.sum()); s = s.copy(phase = Phase.TRADE); return }
        val owed = s.players.filter { it.hand.total > Rules.HAND_LIMIT }.associate { it.id to it.hand.total / 2 }
        s = s.copy(
            pendingDiscards = owed, resumePhase = Phase.TRADE,
            phase = if (owed.isEmpty()) Phase.MOVE_MIST else Phase.DISCARD,
        )
    }

    private fun produce(number: Int) {
        val due = mutableMapOf<PlayerId, Resources>()
        for (h in s.board.hexes) {
            val tile = s.tiles[h.id]
            if (tile.number != number || h.id == s.mist) continue // R3
            for (b in h.vertices.mapNotNull { s.buildings[it] }) {
                val n = if (b.kind == BuildingKind.LIGHTHOUSE) 2 else 1
                due[b.owner] = (due[b.owner] ?: emptyMap()) + mapOf(tile.resource!! to n)
            }
        }
        for (r in Resource.entries) { // X4
            val claims = due.filterValues { it.count(r) > 0 }
            val left = s.bank.count(r)
            if (claims.values.sumOf { it.count(r) } <= left) continue
            for ((p, want) in claims) {
                val keep = if (claims.size == 1) left else 0
                due[p] = want.less(mapOf(r to want.count(r) - keep))
            }
        }
        for ((p, r) in due.toSortedMap()) if (r.total > 0) { take(p, r); log("GAIN", res = r, actor = p) }
    }

    private fun discard(r: Resources) {
        phase(Phase.DISCARD, rule = "L2")
        val owed = s.pendingDiscards[me]
        check(owed != null, "NOTHING_TO_DISCARD", "L2")
        check(r.values.all { it > 0 } && r.total == owed, "BAD_AMOUNT", "L2")
        pay(me, r)
        log("DISCARD", amount = owed, res = r, visibleTo = setOf(me))
        val rest = s.pendingDiscards - me
        s = s.copy(pendingDiscards = rest, phase = if (rest.isEmpty()) Phase.MOVE_MIST else Phase.DISCARD)
    }

    private fun moveMist(h: Int) {
        phase(Phase.MOVE_MIST, rule = "L3")
        check(h in s.tiles.indices, "BAD_ID")
        check(h != s.mist, "SAME_HEX", "L3")
        s = s.copy(mist = h)
        log("MIST")
        s = s.copy(phase = if (s.stealTargets(me).isEmpty()) s.resumePhase else Phase.STEAL)
    }

    private fun steal(target: PlayerId?) {
        phase(Phase.STEAL, rule = "L4")
        if (target != null) {
            check(target in s.stealTargets(me), "BAD_TARGET", "L4")
            val cards = s.players[target].hand.toSortedMap().flatMap { (r, n) -> List(n) { r } }
            val loot = mapOf(cards[random(cards.size)] to 1)
            move(target, me, loot)
            log("STEAL", target = target, amount = 1, res = loot, visibleTo = setOf(me, target))
        }
        s = s.copy(phase = s.resumePhase)
    }

    // --- Comercio

    private fun bankTrade(a: BankTrade) {
        phase(Phase.TRADE)
        check(a.give != a.get, "SAME_RESOURCE", "M2")
        check(s.bank.count(a.get) > 0, "BANK_EMPTY", "C4")
        val give = mapOf(a.give to s.bankRate(me, a.give))
        pay(me, give); take(me, mapOf(a.get to 1))
        log("BANK_TRADE", res = give)
    }

    private fun find(id: Int): Offer = s.offers.find { it.id == id } ?: throw Refusal("OFFER_UNAVAILABLE", null)

    private fun offer(a: OfferCreate) {
        phase(Phase.TRADE)
        val to = if (me == s.active) a.to else a.to ?: s.active
        check(me == s.active || to == s.active, "ACTIVE_PLAYER_REQUIRED", "M1")
        check(to == null || (to in s.players.indices && to != me), "BAD_TARGET", "M1")
        check((a.give.values + a.want.values).all { it > 0 } && a.give.isNotEmpty() && a.want.isNotEmpty(), "EMPTY_SIDE", "X8")
        check(a.give.keys.none { it in a.want }, "SAME_RESOURCE", "X10")
        check(s.offers.none { it.from == me }, "OFFER_ALREADY_OPEN")
        check(s.players[me].hand.covers(a.give), "INSUFFICIENT_RESOURCES")
        s = s.copy(offers = s.offers + Offer(s.nextOfferId, me, to, a.give, a.want), nextOfferId = s.nextOfferId + 1)
    }

    private fun addressed(o: Offer) = o.from != me && (o.to == null || o.to == me)

    private fun accept(id: Int) {
        phase(Phase.TRADE)
        val o = find(id)
        check(addressed(o), "NOT_ADDRESSED_TO_YOU", "M1")
        check(s.players[me].hand.covers(o.want), "INSUFFICIENT_RESOURCES")
        check(s.players[o.from].hand.covers(o.give), "OFFER_UNAVAILABLE") // no revela qué le falta al otro
        move(o.from, me, o.give); move(me, o.from, o.want)
        s = s.copy(offers = s.offers.filter { it.id != id })
        log("TRADE", target = o.from, res = o.want)
    }

    private fun reject(id: Int) {
        phase(Phase.TRADE)
        val o = find(id)
        check(addressed(o), "NOT_ADDRESSED_TO_YOU", "M1")
        val by = o.rejectedBy + me
        val closed = o.to != null || by.size == s.players.size - 1
        s = s.copy(offers = s.offers.mapNotNull { if (it.id != id) it else if (closed) null else it.copy(rejectedBy = by) })
    }

    // --- Construcción

    private fun buildWalkway(e: Int) {
        val free = s.freeWalkways > 0
        if (!free) phase(Phase.BUILD)
        edge(e)
        check(e !in s.walkways, "OCCUPIED", "B5")
        check(s.walkways.values.count { it == me } < Rules.MAX_WALKWAYS, "NO_PIECES", "C6")
        check(s.connectsWalkway(me, e), "NOT_CONNECTED", "B5")
        if (!free) pay(me, Rules.WALKWAY)
        s = s.copy(walkways = s.walkways + (e to me))
        log("WALKWAY")
        if (free) s = s.copy(freeWalkways = if (s.openWalkways(me).isEmpty()) 0 else s.freeWalkways - 1)
        updateCrossing()
    }

    private fun buildShelter(v: Int) {
        phase(Phase.BUILD); vertex(v)
        check(v !in s.buildings, "OCCUPIED", "B6")
        check(s.isOpenSite(v), "TOO_CLOSE", "B6")
        check(s.board.edgesOf[v].any { s.walkways[it.id] == me }, "NOT_CONNECTED", "B6")
        check(s.pieces(me, BuildingKind.SHELTER) < Rules.MAX_SHELTERS, "NO_PIECES", "C6")
        pay(me, Rules.SHELTER)
        s = s.copy(buildings = s.buildings + (v to Building(me, BuildingKind.SHELTER)))
        log("SHELTER")
        updateCrossing()
    }

    private fun buildLighthouse(v: Int) {
        phase(Phase.BUILD); vertex(v)
        check(s.buildings[v] == Building(me, BuildingKind.SHELTER), "NEEDS_OWN_SHELTER", "B7")
        check(s.pieces(me, BuildingKind.LIGHTHOUSE) < Rules.MAX_LIGHTHOUSES, "NO_PIECES", "C6")
        pay(me, Rules.LIGHTHOUSE)
        s = s.copy(buildings = s.buildings + (v to Building(me, BuildingKind.LIGHTHOUSE)))
        log("LIGHTHOUSE")
    }

    /** V1 y X6. */
    private fun updateCrossing() {
        val lengths = s.players.associate { it.id to s.crossingLength(it.id) }
        val best = lengths.values.max()
        val leaders = lengths.filterValues { it == best }.keys
        val owner = when {
            best < Rules.MIN_CROSSING -> null
            s.crossingOwner in leaders -> s.crossingOwner
            else -> leaders.singleOrNull()
        }
        if (owner != s.crossingOwner) {
            s = s.copy(crossingOwner = owner)
            if (owner != null) log("GREAT_CROSSING", actor = owner, amount = best)
        }
    }

    // --- Cartas

    private fun buyCard() {
        phase(Phase.BUILD)
        check(s.deck.isNotEmpty(), "DECK_EMPTY", "C5")
        pay(me, Rules.CARD)
        val card = s.deck.first().copy(boughtOnTurn = s.turn)
        s = s.copy(deck = s.deck.drop(1))
        player(me) { it.copy(cards = it.cards + card) }
        log("BUY_CARD")
    }

    private fun playCard(a: PlayCard) {
        phase(Phase.PRE_ROLL, Phase.TRADE, Phase.BUILD, rule = "T2")
        val card = s.players[me].cards.find { it.id == a.cardId } ?: throw Refusal("BAD_ID", null)
        check(card.kind != CardKind.LEGEND, "NOT_PLAYABLE", "D5")
        check(card.boughtOnTurn < s.turn, "BOUGHT_THIS_TURN", "D2")
        check(!s.cardPlayed, "ONE_CARD_PER_TURN", "X5")
        player(me) { it.copy(cards = it.cards - card) }
        s = s.copy(cardPlayed = true)
        log("PLAY_" + card.kind)
        when (card.kind) {
            CardKind.LOOKOUT -> {
                player(me) { it.copy(lookoutsPlayed = it.lookoutsPlayed + 1) }
                val mine = s.players[me].lookoutsPlayed // V2 y X12: pasa a quien supera al dueño; empatar no alcanza
                val toBeat = s.guardOwner?.let { s.players[it].lookoutsPlayed } ?: (Rules.MIN_GUARD - 1)
                if (s.guardOwner != me && mine > toBeat) { s = s.copy(guardOwner = me); log("COAST_GUARD", amount = mine) }
                s = s.copy(resumePhase = s.phase, phase = Phase.MOVE_MIST, offers = emptyList())
            }
            CardKind.LOW_TIDE -> {
                check(s.openWalkways(me).isNotEmpty(), "NO_PLACE", "X11")
                s = s.copy(freeWalkways = 2)
            }
            CardKind.SALVAGE -> {
                check(a.resources.values.all { it > 0 } && a.resources.total == 2, "BAD_AMOUNT", "X3")
                check(s.bank.covers(a.resources), "BANK_EMPTY", "X3")
                take(me, a.resources); log("GAIN", res = a.resources)
            }
            CardKind.SEA_TOLL -> {
                val r = a.resource ?: throw Refusal("RESOURCE_REQUIRED", "X3")
                for (p in s.players) {
                    val n = p.hand.count(r)
                    if (p.id != me && n > 0) { move(p.id, me, mapOf(r to n)); log("TOLL", p.id, n, mapOf(r to n)) }
                }
            }
            CardKind.LEGEND -> error("inalcanzable")
        }
    }

    // --- Final

    private fun endTurn() {
        phase(Phase.TRADE, Phase.BUILD)
        s = s.copy(
            active = (me + 1) % s.players.size, turn = s.turn + 1, phase = Phase.PRE_ROLL,
            cardPlayed = false, offers = emptyList(), dice = emptyList(),
        )
    }

    /** V3 y D5. */
    private fun checkVictory() {
        val p = s.active
        if (s.turn == 0 || s.totalPoints(p) < Rules.POINTS_TO_WIN) return
        if (s.publicPoints(p) < Rules.POINTS_TO_WIN) {
            player(p) { pl -> pl.copy(cards = pl.cards.map { if (it.kind == CardKind.LEGEND) it.copy(isRevealed = true) else it }) }
        }
        s = s.copy(phase = Phase.GAME_OVER, winner = p, offers = emptyList(), freeWalkways = 0)
        log("WIN", actor = p, amount = s.totalPoints(p))
    }
}
