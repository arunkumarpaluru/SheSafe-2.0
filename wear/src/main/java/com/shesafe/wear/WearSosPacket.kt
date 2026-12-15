package com.shesafe.wear

import java.util.UUID

/** Versioned phone-bridge packet; it is not an authenticated identity assertion. */
object WearSosPacket {
    const val PATH = "/shesafe/sos"
    private const val VERSION = "SHESAFE1"
    private const val EVENT = "SOS"

    fun create(timestampMillis: Long, eventId: String = UUID.randomUUID().toString()): ByteArray {
        require(timestampMillis > 0L) { "timestampMillis must be positive" }
        require(runCatching { UUID.fromString(eventId) }.isSuccess) { "eventId must be a UUID" }
        return "$VERSION|$EVENT|$eventId|$timestampMillis".toByteArray(Charsets.UTF_8)
    }
}
