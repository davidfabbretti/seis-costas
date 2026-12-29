package ar.seiscostas.engine

import ar.seiscostas.protocol.*

/** Datos de la sesión que el motor no conoce. */
data class SessionInfo(
    val connected: Set<PlayerId> = emptySet(),
    val bots: Set<PlayerId> = emptySet(),
    val paused: Boolean = false,
    val remainingMs: Long? = null,
)

private val COLORS = listOf("AMBER", "MAGENTA", "TURQUOISE", "BONE")

private fun GameState.view(info: SessionInfo, viewer: PlayerId?): PublicTvState = PublicTvState(
    rev = rev, phase = phase, paused = info.paused, turn = turn, activePlayerId = active, dice = dice,
    board = BoardView(
        hexes = board.hexes.map { h ->
            val c = h.vertices.map { board.vertices[it] }
            HexView(h.id, h.q, h.r, c.sumOf { it.x } / 6, c.sumOf { it.y } / 6, tiles[h.id].resource, tiles[h.id].number)
        },
        vertices = board.vertices.map { VertexView(it.id, it.x, it.y, buildings[it.id]?.owner, buildings[it.id]?.kind) },
        edges = board.edges.map { EdgeView(it.id, it.a, it.b, walkways[it.id]) },
        ports = ports.map { PortView(it.edgeId, it.resource) },
        mistHexId = mist,
    ),
    bank = bank, deckCount = deck.size, offers = offers,
    log = log.map { e ->
        if (e.visibleTo == null || viewer in e.visibleTo) e.entry else e.entry.copy(resources = emptyMap())
    },
    remainingMs = info.remainingMs, winnerId = winner,
    players = players.map {
        PublicPlayer(
            id = it.id, name = it.name, color = COLORS[it.id], connected = it.id in info.connected, isBot = it.id in info.bots,
            resourceCount = it.hand.total, cardCount = it.cards.size, lookoutsPlayed = it.lookoutsPlayed,
            publicPoints = publicPoints(it.id), hasGreatCrossing = crossingOwner == it.id, hasCoastGuard = guardOwner == it.id,
            crossingLength = crossingLength(it.id),
        )
    },
)

fun GameState.toPublicTvState(info: SessionInfo = SessionInfo()): PublicTvState = view(info, null)

fun GameState.toPrivatePlayerState(p: PlayerId, info: SessionInfo = SessionInfo()) = PrivatePlayerState(
    publicState = view(info, p), playerId = p, hand = players[p].hand,
    cards = players[p].cards.map { CardView(it.id, it.kind, it.boughtOnTurn, it.isRevealed, isPlayable(p, it)) },
    totalPoints = totalPoints(p), mustDiscard = pendingDiscards[p] ?: 0, legal = legalActions(p),
)
