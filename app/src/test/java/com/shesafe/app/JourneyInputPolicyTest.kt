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

    @Test fun removesZeroWidthJoinersAndDirectionMarksFromLabels() {
        assertEquals("Safe place", JourneyInputPolicy.sanitizeDestination("Safe\u200B \u200Fplace"))
        assertEquals("Central station", JourneyInputPolicy.sanitizeDestination("Central\u2060 station"))
    }

    @Test fun removesSoftHyphenAndArabicLetterMark() {
        assertEquals("safe place", JourneyInputPolicy.sanitizeDestination("safe\u00AD place"))
        assertEquals("safe place", JourneyInputPolicy.sanitizeDestination("safe\u061C place"))
    }

    @Test fun destinationSanitizerCollapsesUnicodeWhitespace() {
        assertEquals("Central station", JourneyInputPolicy.sanitizeDestination("Central\u00A0station"))
        assertEquals("Central station", JourneyInputPolicy.sanitizeDestination("Central\u2003station"))
    }

    @Test fun destinationSanitizerNeverSplitsSupplementaryCharacters() {
        assertEquals("A".repeat(79), JourneyInputPolicy.sanitizeDestination("A".repeat(79) + "😀"))
        assertEquals("A".repeat(78) + "😀", JourneyInputPolicy.sanitizeDestination("A".repeat(78) + "😀"))
    }

    @Test fun boundsDestinationLength() {
        assertEquals(
            JourneyInputPolicy.MAX_DESTINATION_LENGTH,
            JourneyInputPolicy.sanitizeDestination("A".repeat(200)).length
        )
    }

    @Test fun blankOrUnsafeDestinationUsesNeutralFallback() {
        assertEquals("your destination", JourneyInputPolicy.sanitizeDestination("  \u0000  "))
        assertEquals("Central Station", JourneyInputPolicy.sanitizeDestination("Central\u0000Station"))
    }



    @Test fun remainingReminderDelayIsClampedAtZero() {
        assertEquals(5_000L, JourneyInputPolicy.remainingDelayMillis(1_000L, 6_000L))
        assertEquals(0L, JourneyInputPolicy.remainingDelayMillis(6_000L, 6_000L))
        assertEquals(0L, JourneyInputPolicy.remainingDelayMillis(7_000L, 6_000L))
    }

    @Test fun remainingReminderDelayRejectsUninitializedClocks() {
        assertEquals(null, JourneyInputPolicy.remainingDelayMillis(0L, 6_000L))
        assertEquals(null, JourneyInputPolicy.remainingDelayMillis(-1L, 6_000L))
        assertEquals(null, JourneyInputPolicy.remainingDelayMillis(1_000L, 0L))
        assertEquals(null, JourneyInputPolicy.remainingDelayMillis(1_000L, -1L))
    }

    @Test fun remainingReminderDelayIsSafeAtLongBoundary() {
        assertEquals(Long.MAX_VALUE - 1L, JourneyInputPolicy.remainingDelayMillis(1L, Long.MAX_VALUE))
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
