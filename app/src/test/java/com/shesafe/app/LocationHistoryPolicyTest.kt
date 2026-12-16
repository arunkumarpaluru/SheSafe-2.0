package com.shesafe.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationHistoryPolicyTest {
    @Test fun acceptsFirstPositiveCaptureTimestamp() {
        assertTrue(LocationHistoryPolicy.accepts(null, 1L))
    }

    @Test fun acceptsStrictlyNewerTimestamp() {
        assertTrue(LocationHistoryPolicy.accepts(1_000L, 1_001L))
    }

    @Test fun rejectsDuplicateTimestamp() {
        assertFalse(LocationHistoryPolicy.accepts(1_000L, 1_000L))
    }

    @Test fun rejectsOutOfOrderTimestamp() {
        assertFalse(LocationHistoryPolicy.accepts(1_000L, 999L))
    }

    @Test fun rejectsZeroAndNegativeTimestamps() {
        assertFalse(LocationHistoryPolicy.accepts(null, 0L))
        assertFalse(LocationHistoryPolicy.accepts(null, -1L))
        assertFalse(LocationHistoryPolicy.accepts(1_000L, -1L))
    }
}
