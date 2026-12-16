package com.shesafe.app

/** Converts per-part Android SMS callbacks into an honest recipient-level status. */
object SmsStatusPolicy {
    fun aggregate(statuses: List<String>, isDelivery: Boolean): String {
        if (statuses.isEmpty() || statuses.size > 255 || statuses.any { it !in setOf("OK", "Pending", "FAILED") }) {
            return "Status unavailable"
        }
        val total = statuses.size
        val confirmed = statuses.count { it == "OK" }
        val pending = statuses.count { it == "Pending" }
        val failed = statuses.count { it == "FAILED" }
        return when {
            confirmed == total && isDelivery -> "Delivered to recipient device (not human acknowledgment)"
            confirmed == total -> "Sent to carrier"
            isDelivery && pending > 0 -> "Delivery report pending: " + confirmed + " of " + total + " parts confirmed"
            pending > 0 && failed > 0 -> "Pending: " + confirmed + " of " + total + " parts confirmed; failed parts awaiting retry"
            pending > 0 -> "Pending: " + confirmed + " of " + total + " parts confirmed"
            isDelivery && failed > 0 -> "Delivery report unavailable for one or more parts"
            failed > 0 -> "Failed: one or more SMS parts"
            else -> "Status unavailable"
        }
    }
}
