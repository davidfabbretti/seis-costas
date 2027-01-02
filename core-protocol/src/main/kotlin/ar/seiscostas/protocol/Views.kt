package ar.seiscostas.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
sealed interface GameView

@Serializable
data class HexView(
    val id: Int, val q: Int, val r: Int, val x: Double, val y: Double,
    val resource: Resource?, val number: Int?,
)

@Serializable
data class VertexView(
    val id: Int, val x: Double, val y: Double,
    val owner: PlayerId? = null, val building: BuildingKind? = null,
)

@Serializable
data class EdgeView(val id: Int, val a: Int, val b: Int, val owner: PlayerId? = null)

/** [resource] nulo indica puerto genérico 3:1. */
@Serializable
data class PortView(val edgeId: Int, val resource: Resource?)

/** Posiciones en radios de hexágono, con el centro del tablero en (0, 0) e y hacia abajo. */
@Serializable
data class BoardView(
    val hexes: List<HexView>, val vertices: List<VertexView>, val edges: List<EdgeView>,
    val ports: List<PortView>, val mistHexId: Int,
)

@Serializable
data class Offer(
    val id: Int, val from: PlayerId, val to: PlayerId?,
    val give: Resources, val want: Resources, val rejectedBy: Set<PlayerId> = emptySet(),
)

/** [resources] llega vacío a quien no puede conocer el dato. */
@Serializable
data class LogEntry(
    val turn: Int, val kind: String, val actor: PlayerId, val target: PlayerId? = null,
    val amount: Int? = null, val resources: Resources = emptyMap(),
)

@Serializable
data class PublicPlayer(
    val id: PlayerId, val name: String, val color: String, val connected: Boolean, val isBot: Boolean,
    val resourceCount: Int, val cardCount: Int, val lookoutsPlayed: Int, val publicPoints: Int,
    val hasGreatCrossing: Boolean, val hasCoastGuard: Boolean, val crossingLength: Int = 0,
)

/** Un mensaje del chat. [n] crece de a uno dentro de la sala. */
@Serializable
data class ChatLine(val n: Int, val from: PlayerId, val text: String)

@Serializable @SerialName("PUBLIC")
data class PublicTvState(
    val rev: Long, val phase: Phase, val paused: Boolean, val turn: Int, val activePlayerId: PlayerId,
    val dice: List<Int>, val board: BoardView, val bank: Resources, val deckCount: Int,
    val offers: List<Offer>, val log: List<LogEntry>, val remainingMs: Long?, val winnerId: PlayerId?,
    val players: List<PublicPlayer>, val chat: List<ChatLine> = emptyList(),
) : GameView

@Serializable
data class CardView(
    val id: Int, val kind: CardKind, val boughtOnTurn: Int, val isRevealed: Boolean, val playable: Boolean,
)

@Serializable
data class LegalActions(
    val shelters: List<Int> = emptyList(),
    val lighthouses: List<Int> = emptyList(),
    val walkways: List<Int> = emptyList(),
    val hexes: List<Int> = emptyList(),
    val stealTargets: List<PlayerId> = emptyList(),
    val cards: List<Int> = emptyList(),
    val bankRates: Resources = emptyMap(),
    val roll: Boolean = false,
    val offer: Boolean = false,
    val startBuild: Boolean = false,
    val buyCard: Boolean = false,
    val endTurn: Boolean = false,
)

@Serializable @SerialName("PRIVATE")
data class PrivatePlayerState(
    @SerialName("public") val publicState: PublicTvState,
    val playerId: PlayerId, val hand: Resources, val cards: List<CardView>,
    val totalPoints: Int, val mustDiscard: Int, val legal: LegalActions,
) : GameView
