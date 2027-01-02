package ar.seiscostas.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

const val PROTOCOL_VERSION = 1

val ProtocolJson = Json {
    encodeDefaults = true
    ignoreUnknownKeys = true
    classDiscriminator = "type"
}

@Serializable
sealed interface Action

/** Acciones de un jugador. Las valida el motor. */
@Serializable
sealed interface PlayerAction : Action

/** Acciones de mesa, solo desde la TV. Las resuelve el servidor. */
@Serializable
sealed interface TableAction : Action

@Serializable @SerialName("PLACE_SHELTER") data class PlaceShelter(val vertexId: Int) : PlayerAction
@Serializable @SerialName("PLACE_WALKWAY") data class PlaceWalkway(val edgeId: Int) : PlayerAction
@Serializable @SerialName("ROLL") data object Roll : PlayerAction
@Serializable @SerialName("DISCARD") data class Discard(val resources: Resources) : PlayerAction
@Serializable @SerialName("MOVE_MIST") data class MoveMist(val hexId: Int) : PlayerAction
@Serializable @SerialName("STEAL") data class Steal(val targetId: PlayerId? = null) : PlayerAction
@Serializable @SerialName("BANK_TRADE") data class BankTrade(val give: Resource, val get: Resource) : PlayerAction
@Serializable @SerialName("OFFER_CREATE")
data class OfferCreate(val to: PlayerId? = null, val give: Resources, val want: Resources) : PlayerAction
@Serializable @SerialName("OFFER_ACCEPT") data class OfferAccept(val offerId: Int) : PlayerAction
@Serializable @SerialName("OFFER_REJECT") data class OfferReject(val offerId: Int) : PlayerAction
@Serializable @SerialName("OFFER_CANCEL") data class OfferCancel(val offerId: Int) : PlayerAction
@Serializable @SerialName("START_BUILD") data object StartBuild : PlayerAction
@Serializable @SerialName("BUILD_WALKWAY") data class BuildWalkway(val edgeId: Int) : PlayerAction
@Serializable @SerialName("BUILD_SHELTER") data class BuildShelter(val vertexId: Int) : PlayerAction
@Serializable @SerialName("BUILD_LIGHTHOUSE") data class BuildLighthouse(val vertexId: Int) : PlayerAction
@Serializable @SerialName("BUY_CARD") data object BuyCard : PlayerAction

/** [resources] se usa con SALVAGE y [resource] con SEA_TOLL. */
@Serializable @SerialName("PLAY_CARD")
data class PlayCard(
    val cardId: Int,
    val resources: Resources = emptyMap(),
    val resource: Resource? = null,
) : PlayerAction

@Serializable @SerialName("END_TURN") data object EndTurn : PlayerAction

/** Mensaje de un jugador para toda la sala. No es una jugada: se puede mandar en cualquier fase. */
@Serializable @SerialName("CHAT") data class Chat(val text: String) : Action

@Serializable @SerialName("ADD_BOT") data class AddBot(val seat: PlayerId) : TableAction
@Serializable @SerialName("START_GAME") data object StartGame : TableAction
@Serializable @SerialName("PAUSE") data object Pause : TableAction
@Serializable @SerialName("RESUME") data object Resume : TableAction
@Serializable @SerialName("SEAT_TO_BOT") data class SeatToBot(val seat: PlayerId, val on: Boolean = true) : TableAction
/** Otra partida con la misma mesa, una vez terminada la anterior. */
@Serializable @SerialName("REMATCH") data object Rematch : TableAction

@Serializable
enum class Role { TV, PLAYER }

@Serializable
sealed interface ClientMessage {
    val v: Int
    val gameId: String
}

@Serializable @SerialName("hello")
data class Hello(
    override val v: Int = PROTOCOL_VERSION,
    override val gameId: String,
    val role: Role,
    val token: String,
) : ClientMessage

@Serializable @SerialName("command")
data class Command(
    override val v: Int = PROTOCOL_VERSION,
    override val gameId: String,
    val cmdId: String,
    val action: Action,
) : ClientMessage

@Serializable
sealed interface ServerMessage

@Serializable @SerialName("state")
data class StateMessage(
    val v: Int = PROTOCOL_VERSION,
    val gameId: String,
    val rev: Long,
    val view: GameView,
) : ServerMessage

@Serializable @SerialName("ack")
data class Ack(val v: Int = PROTOCOL_VERSION, val gameId: String, val cmdId: String, val rev: Long) : ServerMessage

@Serializable @SerialName("reject")
data class Reject(
    val v: Int = PROTOCOL_VERSION,
    val gameId: String,
    val cmdId: String,
    val code: String,
    val ruleId: String? = null,
) : ServerMessage
