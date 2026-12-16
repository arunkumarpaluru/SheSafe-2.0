package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Test

class EmergencyResourceFreshnessPolicyTest {
    @Test fun recentSavedEntryIsNotFlaggedAsStale() {
        assertEquals(
            EmergencyResourceFreshness.RECENT,
            EmergencyResourceFreshnessPolicy.assess(900_000_000_000L, 1_000_000_000_000L)
        )
    }

    @Test fun entryAtAgeBoundaryRemainsRecent() {
        assertEquals(
            EmergencyResourceFreshness.RECENT,
            EmergencyResourceFreshnessPolicy.assess(1_000_000_000_000L - EmergencyResourceFreshnessPolicy.MAX_AGE_MILLIS, 1_000_000_000_000L)
        )
    }

    @Test fun olderEntryRequiresReview() {
        assertEquals(
            EmergencyResourceFreshness.STALE,
            EmergencyResourceFreshnessPolicy.assess(1_000_000_000_000L - EmergencyResourceFreshnessPolicy.MAX_AGE_MILLIS - 1L, 1_000_000_000_000L)
        )
    }

    @Test fun missingNegativeOrFutureDatesAreUnknown() {
        assertEquals(EmergencyResourceFreshness.UNKNOWN, EmergencyResourceFreshnessPolicy.assess(0L, 1_000_000_000_000L))
        assertEquals(EmergencyResourceFreshness.UNKNOWN, EmergencyResourceFreshnessPolicy.assess(-1L, 1_000_000_000_000L))
        assertEquals(EmergencyResourceFreshness.UNKNOWN, EmergencyResourceFreshnessPolicy.assess(1_000_000_000_001L, 1_000_000_000_000L))
        assertEquals(EmergencyResourceFreshness.UNKNOWN, EmergencyResourceFreshnessPolicy.assess(1L, -1L))
    }
}
