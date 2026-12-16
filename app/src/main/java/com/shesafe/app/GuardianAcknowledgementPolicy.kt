package com.shesafe.app

object GuardianAcknowledgementPolicy {
    fun normalizePhone(value: String): String =
        value.filter { it in '0'..'9' || it == '+' }

    fun isEventRecipient(enteredPhone: String, savedPhones: List<String>): Boolean {
        val normalized = normalizePhone(enteredPhone)
        return normalized.isNotBlank() && savedPhones.any { normalizePhone(it) == normalized }
    }

    fun isValidReply(enteredPhone: String, reply: String, savedPhones: List<String>): Boolean =
        isEventRecipient(enteredPhone, savedPhones) && reply.isNotBlank() && reply.length <= 500
}
