package ar.seiscostas.protocol

import kotlinx.serialization.Serializable

/** Número de asiento, de 0 a 3. */
typealias PlayerId = Int
typealias Resources = Map<Resource, Int>

@Serializable
enum class Resource { REED, CORAL, SALT, KELP, SLATE }

@Serializable
enum class CardKind { LOOKOUT, LOW_TIDE, SALVAGE, SEA_TOLL, LEGEND }

@Serializable
enum class BuildingKind { SHELTER, LIGHTHOUSE }

@Serializable
enum class Phase {
    LOBBY, SETUP_SHELTER, SETUP_WALKWAY, PRE_ROLL, DISCARD, MOVE_MIST, STEAL, TRADE, BUILD, GAME_OVER
}
