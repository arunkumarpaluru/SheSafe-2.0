package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeJourneyInputPolicyTest {
    @Test fun destinationIsTrimmedDefaultedAndBounded() {
        assertEquals("Office", SafeJourneyInputPolicy.normalizeDestination("  Office  "))
        assertEquals("your destination", SafeJourneyInputPolicy.normalizeDestination("  "))
        assertEquals(80, SafeJourneyInputPolicy.normalizeDestination("x".repeat(100)).length)
    }

    @Test fun scheduleAcceptsInclusiveDurationBoundaries() {
        val earliest = SafeJourneyInputPolicy.schedule("Home", 1, 1_000L)
        val latest = SafeJourneyInputPolicy.schedule("Home", 1440, 1_000L)
        assertEquals(61_000L, earliest?.etaMillis)
        assertEquals(86_401_000L, latest?.etaMillis)
    }

    @Test fun scheduleRejectsInvalidDurationsAndUnsafeTimestampArithmetic() {
        assertNull(SafeJourneyInputPolicy.schedule("Home", 0, 1_000L))
        assertNull(SafeJourneyInputPolicy.schedule("Home", 1441, 1_000L))
        assertNull(SafeJourneyInputPolicy.schedule("Home", 10, -1L))
        assertNull(SafeJourneyInputPolicy.schedule("Home", 1440, Long.MAX_VALUE - 1L))
    }

    @Test fun scheduleAlwaysReturnsBoundedNonblankDestination() {
        val result = SafeJourneyInputPolicy.schedule("  ".padEnd(90), 5, 0L)
        assertTrue(result != null)
        assertEquals("your destination", result!!.destination)
        assertTrue(result.destination.length <= SafeJourneyInputPolicy.MAX_DESTINATION_LENGTH)
    }
}
