package com.shesafe.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationUploadThrottlePolicyTest {
    @Test fun firstActiveSessionUpdateIsAllowed() {
        assertTrue(LocationUploadThrottlePolicy.shouldUpload(true, "session", false, 1_000L, null))
    }

    @Test fun zeroElapsedTimeIsNotMistakenForMissingPreviousUpload() {
        assertFalse(LocationUploadThrottlePolicy.shouldUpload(true, "session", false, 0L, 0L))
    }

    @Test fun throttlesUpdatesInsideThirtySecondWindow() {
        assertFalse(LocationUploadThrottlePolicy.shouldUpload(true, "session", false, 29_999L, 1L))
        assertTrue(LocationUploadThrottlePolicy.shouldUpload(true, "session", false, 30_001L, 1L))
    }

    @Test fun inactiveOrMissingSessionNeverUploads() {
        assertFalse(LocationUploadThrottlePolicy.shouldUpload(false, "session", false, 60_000L, 0L))
        assertFalse(LocationUploadThrottlePolicy.shouldUpload(true, null, false, 60_000L, 0L))
        assertFalse(LocationUploadThrottlePolicy.shouldUpload(true, " ", false, 60_000L, 0L))
    }

    @Test fun inFlightUploadPreventsConcurrentRequest() {
        assertFalse(LocationUploadThrottlePolicy.shouldUpload(true, "session", true, 60_000L, 0L))
    }

    @Test fun elapsedClockResetAllowsFreshUploadAfterServiceRestartOrReboot() {
        assertTrue(LocationUploadThrottlePolicy.shouldUpload(true, "session", false, 500L, 50_000L))
    }

    @Test fun invalidElapsedTimesAreRejected() {
        assertFalse(LocationUploadThrottlePolicy.shouldUpload(true, "session", false, -1L, 0L))
        assertFalse(LocationUploadThrottlePolicy.shouldUpload(true, "session", false, 10L, -1L))
    }
}
