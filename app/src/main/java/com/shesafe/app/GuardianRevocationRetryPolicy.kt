package com.shesafe.app

/**
 * Classifies guardian revocation failures for bounded retry scheduling.
 *
 * Permission and request-validation failures are terminal. Transient and unknown
 * failures may be retried with WorkManager backoff, but only within the configured
 * retry budget so revocation work cannot loop indefinitely.
 */
object GuardianRevocationRetryPolicy {
    const val MAX_RETRIES = 4
    const val MAX_ATTEMPTS = MAX_RETRIES + 1

    private val permanentErrorCodes = setOf(
        "PERMISSION_DENIED",
        "INVALID_ARGUMENT",
        "NOT_FOUND",
        "FAILED_PRECONDITION",
        "UNAUTHENTICATED"
    )

    fun shouldRetry(errorCode: String?, retryCount: Int = 0): Boolean {
        if (retryCount !in 0 until MAX_RETRIES) return false
        return errorCode?.uppercase() !in permanentErrorCodes
    }
}
