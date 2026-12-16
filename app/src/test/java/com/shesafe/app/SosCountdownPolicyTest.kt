package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SosCountdownPolicyTest {
    @Test fun acceptsConfiguredBoundaryValues() {
        assertTrue(SosCountdownPolicy.isValid(0))
        assertTrue(SosCountdownPolicy.isValid(30))
        assertFalse(SosCountdownPolicy.isValid(-1))
        assertFalse(SosCountdownPolicy.isValid(31))
    }

    @Test fun normalizesCorruptLegacyValues() {
        assertEquals(5, SosCountdownPolicy.normalize(-10))
        assertEquals(5, SosCountdownPolicy.normalize(300))
        assertEquals(15, SosCountdownPolicy.normalize(15))
    }

    @Test fun integerExtremesUseSafeFallbackInsteadOfOverflowing() {
        assertEquals(5, SosCountdownPolicy.normalize(Int.MIN_VALUE))
        assertEquals(5, SosCountdownPolicy.normalize(Int.MAX_VALUE))
        assertFalse(SosCountdownPolicy.sendsImmediately(Int.MIN_VALUE))
        assertFalse(SosCountdownPolicy.sendsImmediately(Int.MAX_VALUE))
    }

    @Test fun onlyZeroMeansImmediateSos() {
        assertTrue(SosCountdownPolicy.sendsImmediately(0))
        assertFalse(SosCountdownPolicy.sendsImmediately(1))
        assertFalse(SosCountdownPolicy.sendsImmediately(30))
        assertFalse(SosCountdownPolicy.sendsImmediately(-1))
    }
}
