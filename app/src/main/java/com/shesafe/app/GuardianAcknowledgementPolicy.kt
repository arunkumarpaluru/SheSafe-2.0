package com.shesafe.app

object GuardianAcknowledgementPolicy {
    fun normalizePhone(value: String): String {
        val candidate = value.trim()
        if (!candidate.matches(Regex("^\\+?[0-9 ()-]+$"))) return ""
        val digits = candidate.filter { it in '0'..'9' }
        if (digits.length !in 7..15) return ""
        return (if (candidate.startsWith("+")) "+" else "") + digits
    }

    fun isEventRecipient(enteredPhone: String, savedPhones: List<String>): Boolean {
        val normalized = normalizePhone(enteredPhone)
        return normalized.isNotBlank() && savedPhones.any { normalizePhone(it) == normalized }
    }

    fun isValidReply(enteredPhone: String, reply: String, savedPhones: List<String>): Boolean =
        isEventRecipient(enteredPhone, savedPhones) && reply.isNotBlank() &&
            reply.codePointCount(0, reply.length) <= 500 &&
            reply.codePoints().noneMatch { codePoint ->
                (Character.isISOControl(codePoint) && !Character.isWhitespace(codePoint)) ||
                    Character.getType(codePoint) == Character.FORMAT.toInt()
            }
}
