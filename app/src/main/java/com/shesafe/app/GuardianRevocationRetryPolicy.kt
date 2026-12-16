package com.shesafe.app

/** Classifies remote revocation failures; WorkManager supplies bounded backoff and retry policy. */
internal object GuardianRevocationRetryPolicy {
    private val permanentCodes = setOf(
        "PERMISSION_DENIED",
        "INVALID_ARGUMENT",
        "NOT_FOUND",
        "FAILED_PRECONDITION",
        "UNAUTHENTICATED"
    )

    fun shouldRetry(errorCode: String?, attempt: Int = 0): Boolean =
        attempt >= 0 && errorCode?.uppercase() !in permanentCodes
}
