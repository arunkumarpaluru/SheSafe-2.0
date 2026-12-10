package com.shesafe.app

import java.util.UUID

object GuardianSmsAcknowledgementPolicy {
    private val command = Regex("(?i)^\\s*SAFE\\s+([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})\\s*$")

    fun parseEventId(message: String): String? {
        val match = command.matchEntire(message) ?: return null
        val value = match.groupValues[1]
        return runCatching { UUID.fromString(value).toString() }.getOrNull()
    }

    fun isSavedRecipient(sender: String, savedPhones: List<String>): Boolean {
        val normalized = GuardianAcknowledgementPolicy.normalizePhone(sender)
        return normalized.isNotBlank() && savedPhones.any {
            GuardianAcknowledgementPolicy.normalizePhone(it) == normalized
        }
    }

    /** Incoming SMS must never replace a manually entered or previously received acknowledgement. */
    fun shouldRecordIncoming(existingSource: String?): Boolean = existingSource.isNullOrBlank()
}
