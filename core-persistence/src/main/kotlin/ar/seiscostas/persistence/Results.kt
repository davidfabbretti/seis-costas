package ar.seiscostas.persistence

import kotlinx.serialization.Serializable

enum class SeatKind { PROFILE, GUEST, BOT }

/** [botTurns]: cuántos de sus [turns] terminó un bot en su lugar. */
@Serializable
data class SeatResult(
    val seat: Int, val kind: SeatKind, val profileId: String?, val points: Int, val won: Boolean, val turns: Int, val botTurns: Int,
)

/** Resultado de una partida con ganador. Son hechos, no puntajes: la fórmula del ranking se decide aparte. */
@Serializable
data class MatchResult(val matchId: String, val endedAt: String, val seats: List<SeatResult>)
