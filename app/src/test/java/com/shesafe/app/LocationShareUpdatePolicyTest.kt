package com.shesafe.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationShareUpdatePolicyTest {
    private val id = "550e8400-e29b-41d4-a716-446655440000"
    private val now = 1_800_000_000_000L

    @Test fun acceptsValidLocationUpdate() {
        assertTrue(LocationShareUpdatePolicy.isValid(id, 0.0, 0.0, 5f, now, now))
        assertTrue(LocationShareUpdatePolicy.isValid(id, -90.0, 180.0, null, now, now))
    }

    @Test fun rejectsInvalidSessionIdentifiers() {
        assertFalse(LocationShareUpdatePolicy.isValid("bad-id", 0.0, 0.0, null, now, now))
    }

    @Test fun rejectsNonFiniteAndOutOfRangeCoordinates() {
        assertFalse(LocationShareUpdatePolicy.isValid(id, Double.NaN, 0.0, null, now, now))
        assertFalse(LocationShareUpdatePolicy.isValid(id, 90.1, 0.0, null, now, now))
        assertFalse(LocationShareUpdatePolicy.isValid(id, 0.0, Double.POSITIVE_INFINITY, null, now, now))
        assertFalse(LocationShareUpdatePolicy.isValid(id, 0.0, -180.1, null, now, now))
    }

    @Test fun rejectsInvalidAccuracyValues() {
        assertFalse(LocationShareUpdatePolicy.isValid(id, 0.0, 0.0, Float.NaN, now, now))
        assertFalse(LocationShareUpdatePolicy.isValid(id, 0.0, 0.0, Float.POSITIVE_INFINITY, now, now))
        assertFalse(LocationShareUpdatePolicy.isValid(id, 0.0, 0.0, -1f, now, now))
    }

    @Test fun rejectsInvalidAndFarFutureTimestamps() {
        assertFalse(LocationShareUpdatePolicy.isValid(id, 0.0, 0.0, null, 0L, now))
        assertFalse(LocationShareUpdatePolicy.isValid(id, 0.0, 0.0, null, -1L, now))
        assertFalse(LocationShareUpdatePolicy.isValid(id, 0.0, 0.0, null, now + 300_001L, now))
        assertFalse(LocationShareUpdatePolicy.isValid(id, 0.0, 0.0, null, now, 0L))
    }


    @Test fun matchesBackendLocationFreshnessWindow() {
        assertTrue(LocationShareUpdatePolicy.isValid(id, 0.0, 0.0, null, now - 120_000L, now))
        assertFalse(LocationShareUpdatePolicy.isValid(id, 0.0, 0.0, null, now - 120_001L, now))
        assertTrue(LocationShareUpdatePolicy.isValid(id, 0.0, 0.0, null, now + 60_000L, now))
        assertFalse(LocationShareUpdatePolicy.isValid(id, 0.0, 0.0, null, now + 60_001L, now))
    }

    @Test fun acceptsOnlySmallFutureClockSkew() {
        assertTrue(LocationShareUpdatePolicy.isValid(id, 0.0, 0.0, null, now + 60_000L, now))
    }

    @Test fun timestampWindowRejectsOneMillisecondOutsideBothBoundaries() {
        assertFalse(LocationShareUpdatePolicy.isValid(id, 0.0, 0.0, null, now - 120_001L, now))
        assertTrue(LocationShareUpdatePolicy.isValid(id, 0.0, 0.0, null, now - 120_000L, now))
        assertTrue(LocationShareUpdatePolicy.isValid(id, 0.0, 0.0, null, now + 60_000L, now))
        assertFalse(LocationShareUpdatePolicy.isValid(id, 0.0, 0.0, null, now + 60_001L, now))
    }

    @Test fun nearMaximumClockFailsClosedInsteadOfOverflowingFutureWindow() {
        val nearMaximum = Long.MAX_VALUE - 30_000L
        assertTrue(LocationShareUpdatePolicy.isValid(id, 0.0, 0.0, null, nearMaximum, nearMaximum))
        assertFalse(LocationShareUpdatePolicy.isValid(id, 0.0, 0.0, null, Long.MAX_VALUE, nearMaximum))
    }    @Test fun acceptsZeroAndUnknownAccuracyWithoutInventingPrecision() {
        assertTrue(LocationShareUpdatePolicy.isValid(id, 0.0, 0.0, 0f, now, now))
        assertTrue(LocationShareUpdatePolicy.isValid(id, 0.0, 0.0, null, now, now))
    }
    @Test fun acceptsBothOppositeGeographicCoordinateCorners() {
        assertTrue(LocationShareUpdatePolicy.isValid(id, 90.0, -180.0, null, now, now))
        assertTrue(LocationShareUpdatePolicy.isValid(id, -90.0, 180.0, null, now, now))
    }

    @Test fun rejectsInvalidUuidVariantsBeforeValidatingLocationPayload() {
        assertFalse(LocationShareUpdatePolicy.isValid("550e8400-e29b-11d4-a716-446655440000", 0.0, 0.0, null, now, now))
        assertFalse(LocationShareUpdatePolicy.isValid("../locationSessions/session", 0.0, 0.0, null, now, now))
    }

    @Test fun rejectsNonFiniteAndNegativeLocationAccuracy() {
        assertFalse(LocationShareUpdatePolicy.isValid(id, 0.0, 0.0, Float.NaN, now, now))
        assertFalse(LocationShareUpdatePolicy.isValid(id, 0.0, 0.0, Float.POSITIVE_INFINITY, now, now))
        assertFalse(LocationShareUpdatePolicy.isValid(id, 0.0, 0.0, -0.1f, now, now))
    }

}
