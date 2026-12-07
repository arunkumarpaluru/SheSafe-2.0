package com.shesafe.app

/**
 * Returns failed segment indexes once every callback has completed.
 * A null result means at least one segment is still pending.
 */
object SmsRetryPolicy {
    fun failedSegments(statuses: List<String>): List<Int>? {
        if (statuses.isEmpty() || statuses.any { it == "Pending" }) return null
        return statuses.indices.filter { statuses[it] == "FAILED" }
    }
}
