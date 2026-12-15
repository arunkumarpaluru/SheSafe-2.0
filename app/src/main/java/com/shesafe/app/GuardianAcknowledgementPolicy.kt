package com.shesafe.app

object GuardianAcknowledgementPolicy {
    /**
     * Keep digits and at most one leading international '+'.
     * Formatting characters are ignored, but an embedded '+' must not
     * become part of the canonical value used for recipient matching.
     */
    fun normalizePhone(value: String): String {
        // Reject non-ASCII decimal digits rather than silently folding lookalikes
        // into the canonical sender number used for guardian identity matching.
        if (value.any { it.isDigit() && it !in '0'..'9' }) return ""
        val digits = value.filter { it in '0'..'9' }
        if (digits.isEmpty()) return ""
        return if (value.trimStart().startsWith("+")) "+$digits" else digits
    }

    fun isEventRecipient(enteredPhone: String, savedPhones: List<String>): Boolean =
        normalizePhone(enteredPhone).let { normalized ->
            normalized.isNotBlank() && savedPhones.any { normalizePhone(it) == normalized }
        }

    fun isValidReply(enteredPhone: String, reply: String, savedPhones: List<String>): Boolean =
        isEventRecipient(enteredPhone, savedPhones) && reply.isNotBlank() && reply.length <= 500
}
