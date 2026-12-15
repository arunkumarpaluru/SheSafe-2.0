package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CachedLocationPolicyTest {
    private fun assess(lat: Double = 12.5, lon: Double = 80.2, timestamp: Long = 1_000_000L, now: Long = 1_060_000L, hasAccuracy: Boolean = true, accuracy: Float = 12f) =
        CachedLocationPolicy.assessment(lat, lon, timestamp, now, hasAccuracy, accuracy)

    @Test fun recentAccurateFixIsLabeledAsLastKnown() {
        assertEquals("Last known device location", assess())
    }

    @Test fun staleFixIsExplicitlyMarkedOutdated() {
        assertEquals("LAST KNOWN LOCATION — MAY BE OUTDATED", assess(timestamp = 1L, now = 121_002L))
    }

    @Test fun poorAccuracyIsDisclosed() {
        assertEquals("Last known location — low accuracy", assess(accuracy = 101f))
    }

    @Test fun invalidCoordinatesAreRejected() {
        assertNull(assess(lat = 91.0))
        assertNull(assess(lon = -181.0))
        assertNull(assess(lat = Double.NaN))
    }

    @Test fun invalidOrFarFutureTimestampIsRejected() {
        assertNull(assess(timestamp = 0L))
        assertNull(assess(timestamp = 1_100_001L, now = 1_000_000L))
    }

    @Test fun smallClockSkewIsToleratedWithoutNegativeAge() {
        assertEquals("Last known device location", assess(timestamp = 1_010_000L, now = 1_000_000L))
        assertEquals(0L, CachedLocationPolicy.ageMinutes(1_010_000L, 1_000_000L))
    }

    @Test fun invalidAccuracyIsRejectedWhenProvided() {
        assertNull(assess(accuracy = Float.NaN))
        assertNull(assess(accuracy = -1f))
    }

    @Test fun accuracyIsIgnoredWhenNotProvided() {
        assertEquals("Last known device location", assess(hasAccuracy = false, accuracy = Float.NaN))
    }

    @Test fun exactStaleAgeBoundaryRemainsLastKnown() {
        assertEquals("Last known device location", assess(timestamp = 1_000_000L, now = 1_120_000L))
    }

    @Test fun locationOlderThanStaleBoundaryIsMarkedOutdated() {
        assertEquals("LAST KNOWN LOCATION — MAY BE OUTDATED", assess(timestamp = 1_000_000L, now = 1_120_001L))
    }

    @Test fun exactAccuracyThresholdIsNotMarkedLow() {
        assertEquals("Last known device location", assess(accuracy = 100f))
    }

    @Test fun acceptsValidGeographicBoundaryCoordinates() {
        assertEquals("Last known device location", assess(lat = -90.0, lon = -180.0))
        assertEquals("Last known device location", assess(lat = 90.0, lon = 180.0))
    }

    @Test fun rejectsNegativeCurrentTime() {
        assertNull(assess(timestamp = 1L, now = -1L))
    }

    @Test fun ageMinutesNeverReportsNegativeAgeForSmallFutureSkew() {
        assertEquals(0L, CachedLocationPolicy.ageMinutes(1_030_000L, 1_000_000L))
    }

    @Test fun futureSkewComparisonDoesNotOverflowAtLargeCurrentTime() {
        assertEquals(
            "Last known device location",
            assess(timestamp = Long.MAX_VALUE, now = Long.MAX_VALUE - 30_000L)
        )
        assertNull(
            assess(timestamp = Long.MAX_VALUE, now = Long.MAX_VALUE - 30_001L)
        )
    }

    @Test fun acceptsCachedTimestampNearLongMaximumWithoutAgeOverflow() {
        assertEquals(
            "Last known device location",
            assess(timestamp = Long.MAX_VALUE - 1_000L, now = Long.MAX_VALUE)
        )
        assertEquals(
            "LAST KNOWN LOCATION — MAY BE OUTDATED",
            assess(timestamp = 1L, now = Long.MAX_VALUE)
        )
        assertEquals(
            Long.MAX_VALUE / 60_000L,
            CachedLocationPolicy.ageMinutes(1L, Long.MAX_VALUE)
        )
    }

    @Test fun ageMinutesRejectsInvalidClockInputs() {
        assertEquals(0L, CachedLocationPolicy.ageMinutes(0L, Long.MAX_VALUE))
        assertEquals(0L, CachedLocationPolicy.ageMinutes(1L, -1L))
    }
    @Test fun acceptsExactFutureClockSkewBoundary() {
        assertEquals("Last known device location", assess(timestamp = 1_030_000L, now = 1_000_000L))
    }

    @Test fun rejectsLongitudeBeyondEasternBoundary() {
        assertNull(assess(lon = 180.0001))
    }

    @Test fun rejectsLatitudeBelowSouthernBoundary() {
        assertNull(assess(lat = -90.0001))
    }

    @Test fun rejectsFutureTimestampBeyondThirtySecondSkew() {
        assertNull(assess(timestamp = 1_030_001L, now = 1_000_000L))
    }

    @Test fun exactAccuracyThresholdIsDisclosedAsUsable() {
        assertEquals("Last known device location", assess(accuracy = 100f))
    }

}
