package com.shesafe.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationSnapshotPolicyTest {
    private val now = 1_800_000_000_000L

    @Test fun acceptsRecentSnapshot() {
        assertTrue(LocationSnapshotPolicy.isShareable(now - 60_000L, now))
    }

    @Test fun acceptsSnapshotAtFiveMinuteBoundary() {
        assertTrue(LocationSnapshotPolicy.isShareable(now - LocationSnapshotPolicy.MAX_AGE_MILLIS, now))
    }

    @Test fun rejectsSnapshotOlderThanFiveMinutes() {
        assertFalse(LocationSnapshotPolicy.isShareable(now - LocationSnapshotPolicy.MAX_AGE_MILLIS - 1L, now))
    }

    @Test fun rejectsTimestampBeyondAllowedFutureClockSkew() {
        assertTrue(LocationSnapshotPolicy.isShareable(now + 30_000L, now))
        assertFalse(LocationSnapshotPolicy.isShareable(now + 30_001L, now))
    }

    @Test fun rejectsExtremeFutureAndPastTimestampValues() {
        assertFalse(LocationSnapshotPolicy.isShareable(Long.MAX_VALUE, 1L))
        assertFalse(LocationSnapshotPolicy.isShareable(1L, Long.MAX_VALUE))
        assertFalse(LocationSnapshotPolicy.isShareable(Long.MIN_VALUE, now))
        assertFalse(LocationSnapshotPolicy.isShareable(now, Long.MIN_VALUE))
    }

    @Test fun acceptsExactMaximumFutureSkewAndRejectsOneMillisecondBeyond() {
        assertTrue(LocationSnapshotPolicy.isShareable(now + LocationSnapshotPolicy.MAX_FUTURE_SKEW_MILLIS, now))
        assertFalse(LocationSnapshotPolicy.isShareable(now + LocationSnapshotPolicy.MAX_FUTURE_SKEW_MILLIS + 1L, now))
    }

    @Test fun rejectsMissingOrInvalidTimestamps() {
        assertFalse(LocationSnapshotPolicy.isShareable(0L, now))
        assertFalse(LocationSnapshotPolicy.isShareable(-1L, now))
        assertFalse(LocationSnapshotPolicy.isShareable(now, 0L))
    }

    @Test fun handlesFutureSkewNearLongMaximumWithoutOverflow() {
        assertTrue(
            LocationSnapshotPolicy.isShareable(
                Long.MAX_VALUE,
                Long.MAX_VALUE - LocationSnapshotPolicy.MAX_FUTURE_SKEW_MILLIS
            )
        )
        assertFalse(
            LocationSnapshotPolicy.isShareable(
                Long.MAX_VALUE,
                Long.MAX_VALUE - LocationSnapshotPolicy.MAX_FUTURE_SKEW_MILLIS - 1L
            )
        )
    }

    @Test fun handlesSnapshotAgeNearLongMaximumWithoutOverflow() {
        assertTrue(
            LocationSnapshotPolicy.isShareable(
                Long.MAX_VALUE - LocationSnapshotPolicy.MAX_AGE_MILLIS,
                Long.MAX_VALUE
            )
        )
        assertFalse(
            LocationSnapshotPolicy.isShareable(
                Long.MAX_VALUE - LocationSnapshotPolicy.MAX_AGE_MILLIS - 1L,
                Long.MAX_VALUE
            )
        )
    }
    @Test fun rejectsSnapshotOneMillisecondBeyondMaximumAge() {
        assertTrue(LocationSnapshotPolicy.isShareable(now - LocationSnapshotPolicy.MAX_AGE_MILLIS, now))
        assertFalse(LocationSnapshotPolicy.isShareable(now - LocationSnapshotPolicy.MAX_AGE_MILLIS - 1L, now))
    }
    @Test fun acceptsSnapshotCapturedAtCurrentInstant() {
        assertTrue(LocationSnapshotPolicy.isShareable(now, now))
    }

    @Test fun rejectsFutureTimestampOneMillisecondBeyondSkew() {
        assertFalse(LocationSnapshotPolicy.isShareable(now + 30_001L, now))
    }

    @Test fun rejectsNegativeCaptureTime() {
        assertFalse(LocationSnapshotPolicy.isShareable(-1L, now))
    }

    @Test fun acceptsSnapshotAtExactMaximumAgeBoundary() {
        assertTrue(LocationSnapshotPolicy.isShareable(now - LocationSnapshotPolicy.MAX_AGE_MILLIS, now))
    }

    @Test fun rejectsFutureTimestampWhenCurrentClockIsInvalid() {
        assertFalse(LocationSnapshotPolicy.isShareable(now + 1L, 0L))
    }

}
