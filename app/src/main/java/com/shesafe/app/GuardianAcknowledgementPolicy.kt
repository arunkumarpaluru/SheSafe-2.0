package com.shesafe.app

object GuardianAcknowledgementPolicy {
    /**
     * Keep digits and at most one leading international '+'.
     * Formatting characters are ignored, but an embedded '+' must not
     * become part of the canonical value used for recipient matching.
     */
    fun normalizePhone(value: String): String {
        val digits = value.filter(Char::isDigit)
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
