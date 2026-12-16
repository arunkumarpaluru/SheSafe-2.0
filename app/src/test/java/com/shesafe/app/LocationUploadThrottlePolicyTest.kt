package com.shesafe.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationUploadThrottlePolicyTest {
    @Test fun firstActiveSessionUpdateIsAllowed() {
        assertTrue(LocationUploadThrottlePolicy.shouldUpload(true, "550e8400-e29b-41d4-a716-446655440000", false, 1_000L, null))
    }

    @Test fun zeroElapsedTimeIsNotMistakenForMissingPreviousUpload() {
        assertFalse(LocationUploadThrottlePolicy.shouldUpload(true, "550e8400-e29b-41d4-a716-446655440000", false, 0L, 0L))
    }

    @Test fun throttlesUpdatesInsideThirtySecondWindow() {
        assertFalse(LocationUploadThrottlePolicy.shouldUpload(true, "550e8400-e29b-41d4-a716-446655440000", false, 29_999L, 1L))
        assertTrue(LocationUploadThrottlePolicy.shouldUpload(true, "550e8400-e29b-41d4-a716-446655440000", false, 30_001L, 1L))
    }

    @Test fun permitsUpdateAtExactThirtySecondBoundary() {
        assertTrue(LocationUploadThrottlePolicy.shouldUpload(true, "550e8400-e29b-41d4-a716-446655440000", false, 30_001L, 1L))
        assertFalse(LocationUploadThrottlePolicy.shouldUpload(true, "550e8400-e29b-41d4-a716-446655440000", false, 30_000L, 1L))
    }

    @Test fun inactiveOrMissingSessionNeverUploads() {
        assertFalse(LocationUploadThrottlePolicy.shouldUpload(false, "550e8400-e29b-41d4-a716-446655440000", false, 60_000L, 0L))
        assertFalse(LocationUploadThrottlePolicy.shouldUpload(true, null, false, 60_000L, 0L))
        assertFalse(LocationUploadThrottlePolicy.shouldUpload(true, " ", false, 60_000L, 0L))
    }

    @Test fun inFlightUploadPreventsConcurrentRequest() {
        assertFalse(LocationUploadThrottlePolicy.shouldUpload(true, "550e8400-e29b-41d4-a716-446655440000", true, 60_000L, 0L))
    }

    @Test fun elapsedClockResetAllowsFreshUploadAfterServiceRestartOrReboot() {
        assertTrue(LocationUploadThrottlePolicy.shouldUpload(true, "550e8400-e29b-41d4-a716-446655440000", false, 500L, 50_000L))
    }

    @Test fun malformedSessionIdNeverUploads() {
        assertFalse(LocationUploadThrottlePolicy.shouldUpload(true, "bad-id", false, 60_000L, null))
    }

    @Test fun invalidElapsedTimesAreRejected() {
        assertFalse(LocationUploadThrottlePolicy.shouldUpload(true, "550e8400-e29b-41d4-a716-446655440000", false, -1L, 0L))
        assertFalse(LocationUploadThrottlePolicy.shouldUpload(true, "550e8400-e29b-41d4-a716-446655440000", false, 10L, -1L))
    }
}

class LocationUploadThrottlePolicyAdditionalTests {

    @Test fun firstUploadIsAllowedAtMonotonicClockZeroWhenNoPriorUploadExists() {
        assertTrue(LocationUploadThrottlePolicy.shouldUpload(
            true, "550e8400-e29b-41d4-a716-446655440000", false, 0L, null
        ))
    }
    @Test fun uppercaseUuidIsAcceptedForAnActiveLocationSession() {
        assertTrue(LocationUploadThrottlePolicy.shouldUpload(
            true, "550E8400-E29B-41D4-A716-446655440000", false, 1_000L, null
        ))
    }
    @Test fun extremeElapsedTimesDoNotOverflowUploadThrottle() {
        assertTrue(LocationUploadThrottlePolicy.shouldUpload(
            true, "550e8400-e29b-41d4-a716-446655440000", false, Long.MAX_VALUE, 0L
        ))
        assertFalse(LocationUploadThrottlePolicy.shouldUpload(
            true, "550e8400-e29b-41d4-a716-446655440000", false, Long.MAX_VALUE, Long.MAX_VALUE
        ))
    }

}
