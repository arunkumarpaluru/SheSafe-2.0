package com.shesafe.app

/**
 * Returns failed segment indexes only after every segment has a recognized terminal
 * SMS_SENT callback state. Null means callback data is incomplete or unrecognized.
 */
object SmsRetryPolicy {
    private val terminalStates = setOf("SENT", "DELIVERED", "FAILED")

    fun failedSegments(statuses: List<String>): List<Int>? {
        if (statuses.isEmpty() || statuses.any { it !in terminalStates }) return null
        return statuses.indices.filter { statuses[it] == "FAILED" }
    }
}
