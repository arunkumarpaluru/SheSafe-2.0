package com.shesafe.app

object GuardianAcknowledgementPolicy {
    /** Canonicalize common formatting without repairing malformed phone input. */
    fun normalizePhone(value: String): String {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.any { !(it in '0'..'9' || it in "+- ()") }) return ""
        val plusCount = trimmed.count { it == '+' }
        val hasLeadingPlus = trimmed.startsWith("+")
        if (plusCount > 1 || (plusCount == 1 && !hasLeadingPlus)) return ""
        val digits = trimmed.filter { it in '0'..'9' }
        if (digits.isEmpty()) return ""
        return if (hasLeadingPlus) "+$digits" else digits
    }

    fun isEventRecipient(enteredPhone: String, savedPhones: List<String>): Boolean =
        normalizePhone(enteredPhone).let { normalized ->
            normalized.isNotBlank() && savedPhones.any { normalizePhone(it) == normalized }
        }

    fun isValidReply(enteredPhone: String, reply: String, savedPhones: List<String>): Boolean =
        isEventRecipient(enteredPhone, savedPhones) && reply.isNotBlank() && reply.length <= 500
}
