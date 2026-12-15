package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FreshLocationPolicyTest {
    private fun assess(
        lat: Double = 12.5,
        lon: Double = 80.2,
        timestamp: Long = 1_000_000L,
        now: Long = 1_005_000L,
        hasAccuracy: Boolean = true,
        accuracy: Float = 12f
    ) = FreshLocationPolicy.assessment(lat, lon, timestamp, now, hasAccuracy, accuracy)

    @Test fun recentAccurateFixIsMarkedFresh() {
        assertEquals("FRESH DEVICE LOCATION", assess())
    }

    @Test fun lowAccuracyFixIsExplicitlyLabeled() {
        assertEquals("FRESH LOCATION — LOW ACCURACY", assess(accuracy = 101f))
    }

    @Test fun rejectsFixOlderThanThirtySeconds() {
        assertNull(assess(timestamp = 1_000_000L, now = 1_030_001L))
    }

    @Test fun acceptsFixAtThirtySecondBoundary() {
        assertEquals("FRESH DEVICE LOCATION", assess(timestamp = 1_000_000L, now = 1_030_000L))
    }

    @Test fun rejectsInvalidCoordinates() {
        assertNull(assess(lat = 91.0))
        assertNull(assess(lon = -181.0))
        assertNull(assess(lat = Double.NaN))
    }

    @Test fun rejectsMissingAndFarFutureTimestamps() {
        assertNull(assess(timestamp = 0L))
        assertNull(assess(timestamp = 1_040_001L, now = 1_000_000L))
    }

    @Test fun rejectsInvalidAccuracy() {
        assertNull(assess(accuracy = Float.NaN))
        assertNull(assess(accuracy = -1f))
    }

    @Test fun unknownAccuracyCanStillBeReportedAsFresh() {
        assertEquals("FRESH DEVICE LOCATION", assess(hasAccuracy = false, accuracy = Float.NaN))
    }

    @Test fun acceptsValidGeographicBoundaryCoordinates() {
        assertEquals("FRESH DEVICE LOCATION", assess(lat = -90.0, lon = -180.0))
        assertEquals("FRESH DEVICE LOCATION", assess(lat = 90.0, lon = 180.0))
    }

    @Test fun accuracyAtOneHundredMetersIsNotMarkedLow() {
        assertEquals("FRESH DEVICE LOCATION", assess(accuracy = 100f))
    }

    @Test fun acceptsFutureTimestampOnlyWithinAllowedClockSkew() {
        assertEquals("FRESH DEVICE LOCATION", assess(timestamp = 1_030_000L, now = 1_000_000L))
        assertNull(assess(timestamp = 1_030_001L, now = 1_000_000L))
    }

    @Test fun rejectsNegativeCurrentTime() {
        assertNull(assess(timestamp = 1L, now = -1L))
    }

    @Test fun handlesTimestampsNearLongMaximumWithoutOverflow() {
        assertEquals(
            "FRESH DEVICE LOCATION",
            assess(timestamp = Long.MAX_VALUE, now = Long.MAX_VALUE)
        )
        assertEquals(
            "FRESH DEVICE LOCATION",
            assess(timestamp = Long.MAX_VALUE - 1_000L, now = Long.MAX_VALUE)
        )
        assertNull(
            assess(timestamp = Long.MAX_VALUE - 31_000L, now = Long.MAX_VALUE)
        )
    }

    @Test fun futureSkewComparisonDoesNotOverflowAtLargeCurrentTime() {
        assertEquals(
            "FRESH DEVICE LOCATION",
            assess(timestamp = Long.MAX_VALUE, now = Long.MAX_VALUE - 30_000L)
        )
        assertNull(
            assess(timestamp = Long.MAX_VALUE, now = Long.MAX_VALUE - 30_001L)
        )
    }
}
