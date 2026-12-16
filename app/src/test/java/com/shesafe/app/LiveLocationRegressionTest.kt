package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveLocationRegressionTest {
    @Test fun recentValidFixIsEligibleForSharing() {
        assertEquals(
            "FRESH DEVICE LOCATION",
            FreshLocationPolicy.assessment(12.5, 80.2, 1_000_000L, 1_010_000L, true, 15f)
        )
    }

    @Test fun staleFixIsNeverPresentedAsCurrent() {
        assertNull(FreshLocationPolicy.assessment(12.5, 80.2, 1_000_000L, 1_030_001L, true, 15f))
    }

    @Test fun invalidCoordinatesAndAccuracyAreRejected() {
        assertNull(FreshLocationPolicy.assessment(91.0, 80.2, 1_000_000L, 1_001_000L, true, 15f))
        assertNull(FreshLocationPolicy.assessment(12.5, 181.0, 1_000_000L, 1_001_000L, true, 15f))
        assertNull(FreshLocationPolicy.assessment(12.5, 80.2, 1_000_000L, 1_001_000L, true, -1f))
    }

    @Test fun lowAccuracyIsDistinguishedFromFreshHighAccuracyFix() {
        assertEquals(
            "FRESH LOCATION — LOW ACCURACY",
            FreshLocationPolicy.assessment(12.5, 80.2, 1_000_000L, 1_001_000L, true, 101f)
        )
    }
}
