package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JourneyInputPolicyTest {
    @Test fun collapsesWhitespaceAndTrimsDestination() {
        assertEquals("Central station", JourneyInputPolicy.sanitizeDestination("  Central   station  "))
    }

    @Test fun removesControlsAndBidirectionalOverrides() {
        assertEquals("Safe place", JourneyInputPolicy.sanitizeDestination("Safe\u0000 \u202Eplace"))
    }

    @Test fun boundsDestinationLength() {
        assertEquals(
            JourneyInputPolicy.MAX_DESTINATION_LENGTH,
            JourneyInputPolicy.sanitizeDestination("A".repeat(200)).length
        )
    }

    @Test fun blankOrUnsafeDestinationUsesNeutralFallback() {
        assertEquals("your destination", JourneyInputPolicy.sanitizeDestination("  \u0000  "))
    }


    @Test fun computesEtaWithoutOverflow() {
        assertEquals(1_800_000_060_000L, JourneyInputPolicy.etaAfter(1_800_000_000_000L, 1))
        assertEquals(1_800_086_400_000L, JourneyInputPolicy.etaAfter(1_800_000_000_000L, 1440))
    }

    @Test fun rejectsInvalidClockAndEtaOverflow() {
        assertEquals(null, JourneyInputPolicy.etaAfter(0L, 10))
        assertEquals(null, JourneyInputPolicy.etaAfter(-1L, 10))
        assertEquals(null, JourneyInputPolicy.etaAfter(Long.MAX_VALUE - 1, 1))
        assertEquals(null, JourneyInputPolicy.etaAfter(1L, 0))
        assertEquals(null, JourneyInputPolicy.etaAfter(1L, 1441))
    }

    @Test fun acceptsOnlyDurationsWithinOneDay() {
        assertTrue(JourneyInputPolicy.isValidDurationMinutes(1))
        assertTrue(JourneyInputPolicy.isValidDurationMinutes(1440))
        assertFalse(JourneyInputPolicy.isValidDurationMinutes(0))
        assertFalse(JourneyInputPolicy.isValidDurationMinutes(-1))
        assertFalse(JourneyInputPolicy.isValidDurationMinutes(1441))
    }
}
