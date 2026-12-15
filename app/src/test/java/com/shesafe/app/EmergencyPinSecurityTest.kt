package com.shesafe.app

import org.junit.Assert.*
import org.junit.Test

class EmergencyPinSecurityTest {
    @Test fun acceptsOnlySixToTwelveAsciiDigits() {
        assertTrue(EmergencyPinSecurity.validate("123456".toCharArray()))
        assertTrue(EmergencyPinSecurity.validate("123456789012".toCharArray()))
        assertFalse(EmergencyPinSecurity.validate("12345".toCharArray()))
        assertFalse(EmergencyPinSecurity.validate("1234567890123".toCharArray()))
        assertFalse(EmergencyPinSecurity.validate("１２３４５６".toCharArray()))
        assertFalse(EmergencyPinSecurity.validate("12a456".toCharArray()))
    }

    @Test fun unlockWithoutPinRequiresReadableSecureStorageAndNoConfiguredPin() {
        assertTrue(EmergencyPinSecurity.shouldUnlockWithoutPin(true, false))
        assertFalse(EmergencyPinSecurity.shouldUnlockWithoutPin(true, true))
        assertFalse(EmergencyPinSecurity.shouldUnlockWithoutPin(false, false))
        assertFalse(EmergencyPinSecurity.shouldUnlockWithoutPin(false, true))
    }

    @Test fun verifierMatchesCorrectPinOnly() {
        val verifier = EmergencyPinSecurity.createVerifier("246810".toCharArray())
        assertTrue(EmergencyPinSecurity.verify("246810".toCharArray(), verifier))
        assertFalse(EmergencyPinSecurity.verify("246811".toCharArray(), verifier))
    }

    @Test fun differentSaltsProduceDifferentHashesForSamePin() {
        val first = EmergencyPinSecurity.createVerifier("123456".toCharArray())
        val second = EmergencyPinSecurity.createVerifier("123456".toCharArray())
        assertFalse(first.salt.contentEquals(second.salt))
        assertFalse(first.hash.contentEquals(second.hash))
    }

    @Test fun rejectsMalformedVerifierAndInvalidPin() {
        assertFalse(EmergencyPinSecurity.verify("123456".toCharArray(), EmergencyPinSecurity.PinVerifier(byteArrayOf(1), byteArrayOf(2))))
        assertFalse(EmergencyPinSecurity.verify("123".toCharArray(), EmergencyPinSecurity.createVerifier("123456".toCharArray())))
    }

    @Test fun lockoutStartsAfterFiveFailuresAndGrowsWithRepeatedFailures() {
        var state = EmergencyPinLockoutPolicy.State(0, 0)
        repeat(4) { state = EmergencyPinLockoutPolicy.recordFailure(state, 1_000L) }
        assertEquals(0L, state.lockedUntilMillis)
        state = EmergencyPinLockoutPolicy.recordFailure(state, 1_000L)
        assertEquals(31_000L, state.lockedUntilMillis)
        state = EmergencyPinLockoutPolicy.recordFailure(state, 2_000L)
        assertEquals(62_000L, state.lockedUntilMillis)
    }

    @Test fun lockoutArithmeticSaturatesAtNumericBoundaries() {
        val nearMaximum = EmergencyPinLockoutPolicy.State(4, 0L)
        val locked = EmergencyPinLockoutPolicy.recordFailure(nearMaximum, Long.MAX_VALUE - 10L)
        assertEquals(Long.MAX_VALUE, locked.lockedUntilMillis)
        val maximumRemaining = EmergencyPinLockoutPolicy.State(Int.MAX_VALUE, Long.MAX_VALUE)
        assertEquals(Long.MAX_VALUE, EmergencyPinLockoutPolicy.remainingLockoutMillis(
            maximumRemaining, Long.MIN_VALUE
        ))
        assertEquals(Long.MAX_VALUE / 1_000L + 1L,
            EmergencyPinLockoutPolicy.remainingLockoutSeconds(maximumRemaining, Long.MIN_VALUE))
        assertEquals(Int.MAX_VALUE, EmergencyPinLockoutPolicy.recordFailure(
            EmergencyPinLockoutPolicy.State(Int.MAX_VALUE, 0L), 1_000L
        ).failures)
    }

    @Test fun corruptNegativePersistedLockoutValuesNormalizeToSafeDefaults() {
        assertEquals(
            EmergencyPinLockoutPolicy.State(0, 0L),
            EmergencyPinLockoutPolicy.normalize(EmergencyPinLockoutPolicy.State(-4, -99L))
        )
    }

    @Test fun normalizationPreservesValidFailureCountAndFutureDeadline() {
        val valid = EmergencyPinLockoutPolicy.State(8, 90_000L)
        assertEquals(valid, EmergencyPinLockoutPolicy.normalize(valid))
    }

    @Test fun thresholdFailureCountWithoutDeadlineFailsClosed() {
        assertEquals(
            EmergencyPinLockoutPolicy.State(
                EmergencyPinLockoutPolicy.FAILURE_THRESHOLD,
                Long.MAX_VALUE
            ),
            EmergencyPinLockoutPolicy.normalize(
                EmergencyPinLockoutPolicy.State(EmergencyPinLockoutPolicy.FAILURE_THRESHOLD, 0L)
            )
        )
    }

    @Test fun expiredNonzeroDeadlineRemainsExpiredAfterNormalization() {
        val expired = EmergencyPinLockoutPolicy.State(6, 1_000L)
        assertEquals(expired, EmergencyPinLockoutPolicy.normalize(expired))
    }

    @Test fun lockoutDurationDoublesAndCapsAtFifteenMinutes() {
        var state = EmergencyPinLockoutPolicy.State(0, 0L)
        val expectedDurations = listOf(30_000L, 60_000L, 120_000L, 240_000L, 480_000L, 900_000L, 900_000L)
        expectedDurations.forEachIndexed { index, duration ->
            state = EmergencyPinLockoutPolicy.recordFailure(
                EmergencyPinLockoutPolicy.State(EmergencyPinLockoutPolicy.FAILURE_THRESHOLD - 1 + index, 0L),
                10_000L
            )
            assertEquals(duration + 10_000L, state.lockedUntilMillis)
        }
        assertEquals(EmergencyPinLockoutPolicy.MAX_LOCKOUT_MS, expectedDurations.last())
    }

    @Test fun recordingFailureNeverShortensAnExistingLockoutDeadline() {
        val existing = EmergencyPinLockoutPolicy.State(4, 100_000L)
        val updated = EmergencyPinLockoutPolicy.recordFailure(existing, 20_000L)
        assertEquals(100_000L, updated.lockedUntilMillis)
        assertEquals(5, updated.failures)
    }

    @Test fun failureCounterNeverOverflows() {
        val updated = EmergencyPinLockoutPolicy.recordFailure(
            EmergencyPinLockoutPolicy.State(Int.MAX_VALUE, 0L),
            1_000L
        )
        assertEquals(Int.MAX_VALUE, updated.failures)
        assertEquals(901_000L, updated.lockedUntilMillis)
    }

    @Test fun remainingLockoutSecondsRoundsUpForPartialSecond() {
        val state = EmergencyPinLockoutPolicy.State(5, 2_001L)
        assertEquals(2L, EmergencyPinLockoutPolicy.remainingLockoutSeconds(state, 1_000L))
        assertEquals(1L, EmergencyPinLockoutPolicy.remainingLockoutSeconds(state, 2_000L))
        assertEquals(0L, EmergencyPinLockoutPolicy.remainingLockoutSeconds(state, 2_001L))
    }

    @Test fun lockoutExpiresAndSuccessfulEntryResetsFailures() {
        val state = EmergencyPinLockoutPolicy.State(7, 90_000L)
        assertEquals(10_000L, EmergencyPinLockoutPolicy.remainingLockoutMillis(state, 80_000L))
        assertEquals(0L, EmergencyPinLockoutPolicy.remainingLockoutMillis(state, 90_000L))
        assertEquals(EmergencyPinLockoutPolicy.State(0, 0), EmergencyPinLockoutPolicy.recordSuccess())
    }
}

    @Test fun negativeClockCannotBypassThresholdLockout() {
        val locked = EmergencyPinLockoutPolicy.recordFailure(
            EmergencyPinLockoutPolicy.State(EmergencyPinLockoutPolicy.FAILURE_THRESHOLD - 1, 0L),
            -1L
        )
        assertEquals(EmergencyPinLockoutPolicy.FAILURE_THRESHOLD, locked.failures)
        assertEquals(Long.MAX_VALUE, locked.lockedUntilMillis)
    }
