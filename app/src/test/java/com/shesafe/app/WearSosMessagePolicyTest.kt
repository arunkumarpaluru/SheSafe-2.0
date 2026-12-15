package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.UUID

class WearSosMessagePolicyTest {
    private val now = 1_800_000_000_000L
    private val eventId = UUID.fromString("d9428888-122b-4a6a-a3a8-3f3f4f3f4f3f").toString()

    @Test
    fun acceptsFreshWellFormedWearMessage() {
        val payload = WearSosMessagePolicy.packet(eventId, now - 1_000L)
        assertEquals(eventId, WearSosMessagePolicy.acceptedEventId(payload, now, emptySet()))
    }

    @Test
    fun rejectsMalformedOrWrongProtocolMessages() {
        assertNull(WearSosMessagePolicy.acceptedEventId("SOS".toByteArray(), now, emptySet()))
        assertNull(WearSosMessagePolicy.acceptedEventId("OTHER|SOS|$eventId|$now".toByteArray(), now, emptySet()))
        assertNull(WearSosMessagePolicy.acceptedEventId("SHESAFE1|SOS|not-a-uuid|$now".toByteArray(), now, emptySet()))
    }

    @Test
    fun rejectsStaleAndFutureMessages() {
        assertNull(WearSosMessagePolicy.acceptedEventId(
            WearSosMessagePolicy.packet(eventId, now - 120_001L), now, emptySet()
        ))
        assertNull(WearSosMessagePolicy.acceptedEventId(
            WearSosMessagePolicy.packet(eventId, now + 30_001L), now, emptySet()
        ))
    }

    @Test
    fun rejectsReplayedEventIds() {
        val payload = WearSosMessagePolicy.packet(eventId, now)
        assertNull(WearSosMessagePolicy.acceptedEventId(payload, now, setOf(eventId)))
    }

    @Test
    fun rejectsOversizedPayload() {
        assertNull(WearSosMessagePolicy.acceptedEventId(ByteArray(161), now, emptySet()))
    }
}
