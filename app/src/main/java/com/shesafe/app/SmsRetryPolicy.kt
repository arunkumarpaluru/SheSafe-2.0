package com.shesafe.app

/**
 * Returns failed segment indexes only after every segment has a recognized terminal
 * SMS_SENT callback state. The receiver persists successful callbacks as "OK".
 * Null means callback data is incomplete or unrecognized.
 */
object SmsRetryPolicy {
    private val terminalStates = setOf("OK", "FAILED")

    fun callbackWaitExpired(runAttemptCount: Int, maxAttempts: Int): Boolean =
        maxAttempts <= 0 || runAttemptCount >= maxAttempts

    fun retryAllowed(retryCount: Int, maxRetries: Int): Boolean =
        retryCount >= 0 && maxRetries > 0 && retryCount < maxRetries

    fun shouldScheduleAfterSubmissionFailure(rejectedSegments: Int, retryCount: Int, maxRetries: Int): Boolean =
        rejectedSegments > 0 && retryAllowed(retryCount, maxRetries)

    fun failedSegments(statuses: List<String>): List<Int>? {
        if (statuses.isEmpty() || statuses.any { it !in terminalStates }) return null
        return statuses.indices.filter { statuses[it] == "FAILED" }
    }
}
