package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationHistoryPolicyTest {
    @Test fun acceptsFirstPositiveCaptureTimestamp() {
        assertTrue(LocationHistoryPolicy.accepts(null, 1L))
    }

    @Test fun acceptsStrictlyNewerTimestamp() {
        assertTrue(LocationHistoryPolicy.accepts(1_000L, 1_001L))
    }

    @Test fun rejectsDuplicateTimestamp() {
        assertFalse(LocationHistoryPolicy.accepts(1_000L, 1_000L))
    }

    @Test fun rejectsOutOfOrderTimestamp() {
        assertFalse(LocationHistoryPolicy.accepts(1_000L, 999L))
    }

    @Test fun rejectsZeroAndNegativeTimestamps() {
        assertFalse(LocationHistoryPolicy.accepts(null, 0L))
        assertFalse(LocationHistoryPolicy.accepts(null, -1L))
        assertFalse(LocationHistoryPolicy.accepts(1_000L, -1L))
    }

    @Test fun acceptsFreshTimestampAtAgeBoundary() {
        assertTrue(LocationHistoryPolicy.isFresh(880_000L, 1_000_000L))
    }

    @Test fun rejectsStaleLocationFix() {
        assertFalse(LocationHistoryPolicy.isFresh(879_999L, 1_000_000L))
    }

    @Test fun rejectsTimestampTooFarInFuture() {
        assertFalse(LocationHistoryPolicy.isFresh(1_030_001L, 1_000_000L))
    }

    @Test fun latestPositiveTimestampIgnoresMalformedAndInvalidRecords() {
        assertEquals(
            2_000L,
            LocationHistoryPolicy.latestPositiveTimestamp(listOf(1_000L, null, 0L, -1L, 2_000L))
        )
    }

    @Test fun latestPositiveTimestampReturnsNullWhenNoValidRecordsExist() {
        assertEquals(
            null,
            LocationHistoryPolicy.latestPositiveTimestamp(listOf(null, 0L, -1L))
        )
    }

    @Test fun acceptsCoordinatesAtValidBoundaries() {
        assertTrue(LocationHistoryPolicy.isValidCoordinate(-90.0, 180.0))
        assertTrue(LocationHistoryPolicy.isValidCoordinate(90.0, -180.0))
    }

    @Test fun rejectsInvalidCoordinates() {
        assertFalse(LocationHistoryPolicy.isValidCoordinate(90.1, 0.0))
        assertFalse(LocationHistoryPolicy.isValidCoordinate(0.0, -180.1))
        assertFalse(LocationHistoryPolicy.isValidCoordinate(Double.NaN, 0.0))
        assertFalse(LocationHistoryPolicy.isValidCoordinate(0.0, Double.POSITIVE_INFINITY))
    }

    @Test fun acceptsTimestampWithinFutureClockSkew() {
        assertTrue(LocationHistoryPolicy.isFresh(1_030_000L, 1_000_000L))
    }

    @Test fun rejectsInvalidClockAndCaptureTimestamps() {
        assertFalse(LocationHistoryPolicy.isFresh(0L, 1_000_000L))
        assertFalse(LocationHistoryPolicy.isFresh(-1L, 1_000_000L))
        assertFalse(LocationHistoryPolicy.isFresh(1L, -1L))
    }
}
