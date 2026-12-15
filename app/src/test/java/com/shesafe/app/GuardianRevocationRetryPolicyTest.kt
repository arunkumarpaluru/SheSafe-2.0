package com.shesafe.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardianRevocationRetryPolicyTest {
    @Test
    fun permanentServerErrorsDoNotRetry() {
        listOf("PERMISSION_DENIED", "INVALID_ARGUMENT", "NOT_FOUND", "FAILED_PRECONDITION", "UNAUTHENTICATED")
            .forEach { code -> assertFalse("$code must not retry", GuardianRevocationRetryPolicy.shouldRetry(code)) }
    }

    @Test
    fun transientAndUnknownErrorsRetryWithinAttemptLimit() {
        listOf(null, "UNAVAILABLE", "DEADLINE_EXCEEDED", "INTERNAL", "UNKNOWN")
            .forEach { code -> assertTrue("$code should retry", GuardianRevocationRetryPolicy.shouldRetry(code, 0)) }
    }

    @Test
    fun retriesStopAtConfiguredAttemptLimit() {
        assertFalse(
            GuardianRevocationRetryPolicy.shouldRetry("UNAVAILABLE", GuardianRevocationRetryPolicy.MAX_RETRIES)
        )
        assertFalse(GuardianRevocationRetryPolicy.shouldRetry(null, GuardianRevocationRetryPolicy.MAX_RETRIES + 1))
    }
}
