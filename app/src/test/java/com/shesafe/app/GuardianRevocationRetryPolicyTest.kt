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
    fun transientAndUnknownErrorsRemainRetryable() {
        listOf(null, "UNAVAILABLE", "DEADLINE_EXCEEDED", "INTERNAL", "UNKNOWN")
            .forEach { code -> assertTrue("$code should retry", GuardianRevocationRetryPolicy.shouldRetry(code, 0)) }
    }

    @Test
    fun transientErrorsRemainRetryableWithWorkManagerBackoff() {
        assertTrue(GuardianRevocationRetryPolicy.shouldRetry("UNAVAILABLE", 20))
        assertTrue(GuardianRevocationRetryPolicy.shouldRetry(null, 100))
        assertFalse(GuardianRevocationRetryPolicy.shouldRetry("UNAVAILABLE", -1))
    }
}

class GuardianRevocationRetryPolicyAdditionalTests {

    @Test fun permanentErrorClassificationIsCaseInsensitive() {
        listOf("permission_denied", "Invalid_Argument", "not_found", "failed_precondition", "unauthenticated")
            .forEach { code -> assertFalse("$code must not retry", GuardianRevocationRetryPolicy.shouldRetry(code)) }
    }

}
