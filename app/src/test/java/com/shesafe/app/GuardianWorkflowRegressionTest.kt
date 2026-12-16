package com.shesafe.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardianWorkflowRegressionTest {
    @Test fun transientRevocationErrorsRetryWithinLimit() {
        assertTrue(GuardianRevocationRetryPolicy.shouldRetry("UNAVAILABLE", 0))
        assertTrue(GuardianRevocationRetryPolicy.shouldRetry("DEADLINE_EXCEEDED", 1))
    }

    @Test fun permanentRevocationErrorsDoNotRetry() {
        assertFalse(GuardianRevocationRetryPolicy.shouldRetry("PERMISSION_DENIED", 0))
        assertFalse(GuardianRevocationRetryPolicy.shouldRetry("NOT_FOUND", 0))
    }

    @Test fun retriesStopAtConfiguredLimit() {
        assertFalse(
            GuardianRevocationRetryPolicy.shouldRetry(
                "UNAVAILABLE",
                GuardianRevocationRetryPolicy.MAX_RETRIES
            )
        )
    }

    @Test fun invalidAttemptCountsCannotExtendRetryWindow() {
        assertFalse(GuardianRevocationRetryPolicy.shouldRetry(null, -1))
    }
}
