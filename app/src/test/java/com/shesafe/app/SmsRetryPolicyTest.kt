package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SmsRetryPolicyTest {
    @Test fun waitsUntilEverySegmentHasReported() {
        assertNull(SmsRetryPolicy.failedSegments(listOf("FAILED", "Pending", "SENT")))
    }

    @Test fun waitsWhenCallbackStateIsUnknown() {
        assertNull(SmsRetryPolicy.failedSegments(listOf("SENT", "UNKNOWN")))
    }

    @Test fun retriesOnlyFailedSegments() {
        assertEquals(listOf(1, 3), SmsRetryPolicy.failedSegments(listOf("SENT", "FAILED", "DELIVERED", "FAILED")))
    }

    @Test fun returnsEmptyListWhenNoSegmentsFailed() {
        assertEquals(emptyList<Int>(), SmsRetryPolicy.failedSegments(listOf("SENT", "DELIVERED")))
    }

    @Test fun rejectsEmptyStatusList() {
        assertNull(SmsRetryPolicy.failedSegments(emptyList()))
    }
}
