package ar.seiscostas.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

class ProtocolTest {
    private fun roundTrip(m: ClientMessage) =
        assertEquals(m, ProtocolJson.decodeFromString<ClientMessage>(ProtocolJson.encodeToString<ClientMessage>(m)))

    @Test fun `los ejemplos del contrato se decodifican`() {
        assertEquals(
            Hello(gameId = "g1", role = Role.PLAYER, token = "..."),
            ProtocolJson.decodeFromString<ClientMessage>("""{"v":1,"type":"hello","gameId":"g1","role":"PLAYER","token":"..."}"""),
        )
        assertEquals(
            Command(gameId = "g1", cmdId = "c-81", action = BuildShelter(17)),
            ProtocolJson.decodeFromString<ClientMessage>(
                """{"v":1,"type":"command","gameId":"g1","cmdId":"c-81","action":{"type":"BUILD_SHELTER","vertexId":17}}""",
            ),
        )
        assertEquals(
            OfferCreate(null, mapOf(Resource.REED to 1), mapOf(Resource.SALT to 1)),
            ProtocolJson.decodeFromString<Action>("""{"type":"OFFER_CREATE","to":null,"give":{"REED":1},"want":{"SALT":1}}"""),
        )
        assertEquals(
            Reject(gameId = "g1", cmdId = "c-81", code = "TOO_CLOSE", ruleId = "B6"),
            ProtocolJson.decodeFromString<ServerMessage>(
                """{"v":1,"type":"reject","gameId":"g1","cmdId":"c-81","code":"TOO_CLOSE","ruleId":"B6"}""",
            ),
        )
    }

    @Test fun `todas las acciones van y vuelven sin pérdida`() {
        val r = mapOf(Resource.KELP to 2)
        listOf(
            PlaceShelter(1), PlaceWalkway(1), Roll, Discard(r), MoveMist(1), Steal(2), Steal(),
            BankTrade(Resource.REED, Resource.SALT), OfferCreate(1, r, mapOf(Resource.SLATE to 1)), OfferAccept(1),
            OfferReject(1), OfferCancel(1), StartBuild, BuildWalkway(1), BuildShelter(1), BuildLighthouse(1), BuyCard,
            PlayCard(1, r, Resource.CORAL), EndTurn, AddBot(1), StartGame, Pause, Resume, SeatToBot(3), SeatToBot(3, on = false),
        ).forEach { roundTrip(Command(gameId = "g", cmdId = "c", action = it)) }
    }

    @Test fun `una acción desconocida se rechaza`() {
        assertFails { ProtocolJson.decodeFromString<Action>("""{"type":"WIN"}""") }
    }
}
