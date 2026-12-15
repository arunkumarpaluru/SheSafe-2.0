package com.shesafe.app

import java.util.UUID

/**
 * Returns failed segment indexes only after every segment has a recognized terminal
 * SMS_SENT callback state. The receiver persists successful callbacks as "OK".
 * Null means callback data is incomplete or unrecognized.
 */
object SmsRetryPolicy {
    private val terminalStates = setOf("OK", "FAILED")

    /** Retry work is keyed to the canonical UUID created for an SOS event. */
    fun isValidEventId(value: String?): Boolean {
        if (value.isNullOrBlank()) return false
        return runCatching { UUID.fromString(value).toString() == value.lowercase() }.getOrDefault(false)
    }

    fun isValidRetryInput(eventId: String?, phone: String?): Boolean =
        isValidEventId(eventId) && !phone.isNullOrBlank() && phone.length <= 32 &&
            phone.all { it.isDigit() || it in "+- ()" }

    fun callbackWaitExpired(runAttemptCount: Int, maxAttempts: Int): Boolean =
        maxAttempts <= 0 || runAttemptCount >= maxAttempts

    fun retryAllowed(retryCount: Int, maxRetries: Int): Boolean =
        retryCount >= 0 && maxRetries > 0 && retryCount < maxRetries

    fun shouldScheduleAfterSubmissionFailure(rejectedSegments: Int, retryCount: Int, maxRetries: Int): Boolean =
        rejectedSegments > 0 && retryAllowed(retryCount, maxRetries)

    /** Delivery-receipt failures never trigger another SMS; only failed send callbacks can. */
    fun shouldRetryAfterCallback(
        isDelivery: Boolean,
        success: Boolean,
        retryCount: Int,
        maxRetries: Int
    ): Boolean = !isDelivery && !success && retryAllowed(retryCount, maxRetries)

    fun isValidCallback(
        partIndex: Int,
        partCount: Int,
        callbackAttempt: Int,
        currentAttempt: Int = 0,
        expectedPartCount: Int = partCount
    ): Boolean =
        partCount in 1..255 && partIndex in 0 until partCount &&
            expectedPartCount in 1..255 && partCount == expectedPartCount &&
            callbackAttempt >= 0 && currentAttempt >= 0 && callbackAttempt <= currentAttempt

    /** Accept one terminal callback per part and attempt; newer retries may supersede older states. */
    fun shouldApplyCallback(existingStatus: String, existingAttempt: Int, incomingAttempt: Int): Boolean =
        incomingAttempt >= 0 && (incomingAttempt > existingAttempt ||
            incomingAttempt == existingAttempt && existingStatus == "Pending")

    fun failedSegments(statuses: List<String>): List<Int>? {
        if (statuses.isEmpty() || statuses.any { it !in terminalStates }) return null
        return statuses.indices.filter { statuses[it] == "FAILED" }
    }
}
