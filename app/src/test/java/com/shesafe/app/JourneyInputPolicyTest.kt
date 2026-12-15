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

    @Test fun acceptsOnlyDurationsWithinOneDay() {
        assertTrue(JourneyInputPolicy.isValidDurationMinutes(1))
        assertTrue(JourneyInputPolicy.isValidDurationMinutes(1440))
        assertFalse(JourneyInputPolicy.isValidDurationMinutes(0))
        assertFalse(JourneyInputPolicy.isValidDurationMinutes(-1))
        assertFalse(JourneyInputPolicy.isValidDurationMinutes(1441))
    }
}
