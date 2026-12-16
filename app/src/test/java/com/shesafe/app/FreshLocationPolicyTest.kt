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

    @Test fun rejectsUninitializedCurrentClock() {
        assertNull(assess(timestamp = 1_000_000L, now = 0L))
    }

    @Test fun rejectsFutureTimestampAtLongMaximumWithoutOverflow() {
        assertNull(assess(timestamp = Long.MAX_VALUE, now = 1_000_000L))
    }

    @Test fun acceptsMaximumTimestampWhenClockMatchesIt() {
        assertEquals("FRESH DEVICE LOCATION", assess(timestamp = Long.MAX_VALUE, now = Long.MAX_VALUE))
    }

    @Test fun acceptsFutureTimestampAtThirtySecondSkewBoundary() {
        assertEquals("FRESH DEVICE LOCATION", assess(timestamp = 1_030_000L, now = 1_000_000L))
    }

    @Test fun rejectsFutureTimestampOneMillisecondBeyondSkewBoundary() {
        assertNull(assess(timestamp = 1_030_001L, now = 1_000_000L))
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
}

class FreshLocationPolicyAdditionalTests {
    private fun assess(lat: Double = 12.5, lon: Double = 80.2, timestamp: Long = 1_000_000L, now: Long = 1_005_000L, hasAccuracy: Boolean = true, accuracy: Float = 12f) =
        FreshLocationPolicy.assessment(lat, lon, timestamp, now, hasAccuracy, accuracy)

    @Test fun exactlyOneHundredMetersIsNotClassifiedAsLowAccuracy() {
        assertEquals("FRESH DEVICE LOCATION", assess(accuracy = 100f))
        assertEquals("FRESH LOCATION — LOW ACCURACY", assess(accuracy = 100.01f))
    }
    @Test fun acceptsBothGeographicCoordinateExtremes() {
        assertEquals("FRESH DEVICE LOCATION", assess(lat = -90.0, lon = -180.0))
        assertEquals("FRESH DEVICE LOCATION", assess(lat = 90.0, lon = 180.0))
    }

}
