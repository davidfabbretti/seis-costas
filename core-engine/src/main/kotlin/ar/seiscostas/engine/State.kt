package ar.seiscostas.engine

import ar.seiscostas.protocol.BuildingKind
import ar.seiscostas.protocol.CardKind
import ar.seiscostas.protocol.LogEntry
import ar.seiscostas.protocol.Offer
import ar.seiscostas.protocol.Phase
import ar.seiscostas.protocol.PlayerId
import ar.seiscostas.protocol.Resource
import ar.seiscostas.protocol.Resources
import kotlinx.serialization.Serializable

@Serializable data class Tile(val resource: Resource?, val number: Int?)
@Serializable data class Port(val edgeId: Int, val resource: Resource?)
@Serializable data class Building(val owner: PlayerId, val kind: BuildingKind)
@Serializable data class Card(val id: Int, val kind: CardKind, val boughtOnTurn: Int = 0, val isRevealed: Boolean = false)

@Serializable
data class Player(
    val id: PlayerId,
    val name: String,
    val hand: Resources = emptyMap(),
    val cards: List<Card> = emptyList(),
    val lookoutsPlayed: Int = 0,
)

/** [visibleTo] nulo significa que los recursos del evento son públicos. */
@Serializable
data class GameEvent(val entry: LogEntry, val visibleTo: Set<PlayerId>? = null)

/** Estado completo y secreto. Nunca sale del servidor: los clientes reciben vistas. */
@Serializable
data class GameState(
    val radius: Int,
    val tiles: List<Tile>,
    val ports: List<Port>,
    val mist: Int,
    val players: List<Player>,
    val first: PlayerId,
    val active: PlayerId,
    val deck: List<Card>,
    val rng: Long,
    val bank: Resources = Resource.entries.associateWith { Rules.BANK_PER_RESOURCE },
    val buildings: Map<Int, Building> = emptyMap(),
    val walkways: Map<Int, PlayerId> = emptyMap(),
    val phase: Phase = Phase.SETUP_SHELTER,
    val resumePhase: Phase = Phase.TRADE,
    val turn: Int = 0,
    val setupStep: Int = 0,
    val setupVertex: Int? = null,
    val dice: List<Int> = emptyList(),
    val pendingDiscards: Map<PlayerId, Int> = emptyMap(),
    val cardPlayed: Boolean = false,
    val freeWalkways: Int = 0,
    val offers: List<Offer> = emptyList(),
    val nextOfferId: Int = 1,
    val crossingOwner: PlayerId? = null,
    val guardOwner: PlayerId? = null,
    val winner: PlayerId? = null,
    val rev: Long = 0,
    val log: List<GameEvent> = emptyList(),
) {
    val board: Board get() = Board.of(radius)
}

object Rules {
    const val BANK_PER_RESOURCE = 19
    const val MAX_WALKWAYS = 15
    const val MAX_SHELTERS = 5
    const val MAX_LIGHTHOUSES = 4
    const val POINTS_TO_WIN = 10
    const val HAND_LIMIT = 7
    const val MIN_CROSSING = 5
    const val MIN_GUARD = 3

    val WALKWAY = mapOf(Resource.CORAL to 1, Resource.REED to 1)
    val SHELTER = mapOf(Resource.CORAL to 1, Resource.REED to 1, Resource.SALT to 1, Resource.KELP to 1)
    val LIGHTHOUSE = mapOf(Resource.SLATE to 3, Resource.KELP to 2)
    val CARD = mapOf(Resource.SLATE to 1, Resource.SALT to 1, Resource.KELP to 1)

    /** C5 y X3. */
    val DECK = mapOf(
        CardKind.LOOKOUT to 14, CardKind.LOW_TIDE to 2, CardKind.SALVAGE to 2,
        CardKind.SEA_TOLL to 2, CardKind.LEGEND to 5,
    )
}

/** SplitMix64: su estado es un Long, así que la partida se reanuda con el mismo azar. */
internal class Rng(var state: Long) {
    private fun next(): Long {
        state += -0x61c8864680b583ebL
        var z = state
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }

    fun nextInt(bound: Int): Int = (next() ushr 1).mod(bound)
    fun <T> shuffle(items: List<T>): List<T> = items.toMutableList().also {
        for (i in it.lastIndex downTo 1) {
            val j = nextInt(i + 1)
            val t = it[i]; it[i] = it[j]; it[j] = t
        }
    }
}

internal val Resources.total: Int get() = values.sum()
internal fun Resources.count(r: Resource): Int = this[r] ?: 0
internal fun Resources.covers(cost: Resources): Boolean = cost.all { (r, n) -> count(r) >= n }
internal operator fun Resources.plus(o: Resources): Resources =
    Resource.entries.associateWith { count(it) + o.count(it) }.filterValues { it != 0 }
internal fun Resources.less(o: Resources): Resources =
    Resource.entries.associateWith { count(it) - o.count(it) }.filterValues { it != 0 }
