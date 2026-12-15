package com.shesafe.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class WearSosPacketTest {
    @Test fun createsVersionedSosPacketWithUuidAndTimestamp() {
        val id = "d9428888-122b-4a6a-a3a8-3f3f4f3f4f3f"
        val packet = WearSosPacket.create(1_800_000_000_000L, id).toString(Charsets.UTF_8)
        assertEquals("SHESAFE1|SOS|$id|1800000000000", packet)
        assertEquals(4, packet.split('|').size)
    }

    @Test fun createsUniqueEventIdsByDefault() {
        val first = WearSosPacket.create(1_800_000_000_000L).toString(Charsets.UTF_8).split('|')[2]
        val second = WearSosPacket.create(1_800_000_000_000L).toString(Charsets.UTF_8).split('|')[2]
        assertNotEquals(first, second)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonUuidEventIds() {
        WearSosPacket.create(1_800_000_000_000L, "not-a-uuid")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonPositiveTimestamps() {
        WearSosPacket.create(0L)
    }
}
