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

    @Test fun staleAgeBoundaryIsInclusiveOnlyAfterTwoMinutes() {
        assertEquals("Last known device location", assess(timestamp = 1_000_000L, now = 1_120_000L))
        assertEquals("LAST KNOWN LOCATION — MAY BE OUTDATED", assess(timestamp = 1_000_000L, now = 1_120_001L))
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

    @Test fun rejectsUninitializedClockForCachedLocationAssessment() {
        assertNull(assess(timestamp = 1_000_000L, now = 0L))
        assertNull(assess(timestamp = 1_000_000L, now = -1L))
    }

    @Test fun acceptsFutureClockSkewAtThirtySecondBoundary() {
        assertEquals(
            "Last known device location",
            assess(timestamp = 1_030_000L, now = 1_000_000L)
        )
    }

    @Test fun rejectsExtremeFutureTimestampWithoutOverflow() {
        assertNull(assess(timestamp = Long.MAX_VALUE, now = 1_000_000L))
    }

    @Test fun ageMinutesHandlesInvalidAndExtremeTimestampsSafely() {
        assertEquals(0L, CachedLocationPolicy.ageMinutes(Long.MIN_VALUE, Long.MAX_VALUE))
        assertEquals(0L, CachedLocationPolicy.ageMinutes(Long.MAX_VALUE, Long.MIN_VALUE))
        assertEquals((Long.MAX_VALUE - 1L) / 60_000L, CachedLocationPolicy.ageMinutes(1L, Long.MAX_VALUE))
    }

    @Test fun invalidAccuracyIsRejectedWhenProvided() {
        assertNull(assess(accuracy = Float.NaN))
        assertNull(assess(accuracy = -1f))
    }

    @Test fun accuracyIsIgnoredWhenNotProvided() {
        assertEquals("Last known device location", assess(hasAccuracy = false, accuracy = Float.NaN))
    }

    @Test fun futureTimestampSkewIsAcceptedOnlyThroughThirtySeconds() {
        assertEquals("Last known device location", assess(timestamp = 1_030_000L, now = 1_000_000L))
        assertNull(assess(timestamp = 1_030_001L, now = 1_000_000L))
    }

    @Test fun accuracyWarningStartsOnlyAboveOneHundredMeters() {
        assertEquals("Last known device location", assess(accuracy = 100f))
        assertEquals("Last known location — low accuracy", assess(accuracy = 100.01f))
    }
}

class CachedLocationPolicyAdditionalTests {
    private fun assess(lat: Double = 12.5, lon: Double = 80.2, timestamp: Long = 1_000_000L, now: Long = 1_060_000L, hasAccuracy: Boolean = true, accuracy: Float = 12f) =
        CachedLocationPolicy.assessment(lat, lon, timestamp, now, hasAccuracy, accuracy)

    @Test fun ageMinutesUsesWholeElapsedMinutesWithoutRoundingUp() {
        assertEquals(0L, CachedLocationPolicy.ageMinutes(1_000_000L, 1_059_999L))
        assertEquals(1L, CachedLocationPolicy.ageMinutes(1_000_000L, 1_060_000L))
        assertEquals(1L, CachedLocationPolicy.ageMinutes(1_000_000L, 1_119_999L))
        assertEquals(2L, CachedLocationPolicy.ageMinutes(1_000_000L, 1_120_000L))
    }
    @Test fun acceptsBothGeographicCoordinateExtremes() {
        assertEquals("Last known device location", assess(lat = -90.0, lon = -180.0))
        assertEquals("Last known device location", assess(lat = 90.0, lon = 180.0))
    }

    @Test fun invalidClockInputsProduceSafeZeroAge() {
        assertEquals(0L, CachedLocationPolicy.ageMinutes(0L, 1_000_000L))
        assertEquals(0L, CachedLocationPolicy.ageMinutes(1_000_000L, 0L))
        assertEquals(0L, CachedLocationPolicy.ageMinutes(1_000_001L, 1_000_000L))
    }

    @Test fun staleLabelBeginsOnlyAfterTheTwoMinuteThreshold() {
        assertEquals("Last known device location", assess(timestamp = 1_000_000L, now = 1_120_000L))
        assertEquals("LAST KNOWN LOCATION — MAY BE OUTDATED", assess(timestamp = 1_000_000L, now = 1_120_001L))
    }

}
