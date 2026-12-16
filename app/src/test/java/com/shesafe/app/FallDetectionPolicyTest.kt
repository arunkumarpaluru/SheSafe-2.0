package com.shesafe.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FallDetectionPolicyTest {
    @Test fun requiresFreeFallThenImpactThenInactivity() {
        val policy = FallDetectionPolicy()
        assertFalse(policy.onAcceleration(1.5f, 1_000))
        assertFalse(policy.onAcceleration(25f, 1_500))
        assertFalse(policy.onAcceleration(9.8f, 9_000))
        assertFalse(policy.onAcceleration(9.8f, 9_600))
        assertTrue(policy.onAcceleration(9.8f, 17_100))
        assertFalse(policy.onAcceleration(9.8f, 10_000))
    }

    @Test fun ignoresImpactWithoutFreeFall() {
        val policy = FallDetectionPolicy()
        assertFalse(policy.onAcceleration(28f, 1_000))
        assertFalse(policy.onAcceleration(9.8f, 12_000))
    }

    @Test fun movementRestartsInactivityWindow() {
        val policy = FallDetectionPolicy()
        policy.onAcceleration(1f, 1_000)
        policy.onAcceleration(24f, 1_300)
        assertFalse(policy.onAcceleration(9.8f, 7_000))
        assertFalse(policy.onAcceleration(16f, 8_000))
        assertFalse(policy.onAcceleration(9.8f, 15_000))
        assertTrue(policy.onAcceleration(9.8f, 23_100))
    }

    @Test fun resetClearsCandidateState() {
        val policy = FallDetectionPolicy()
        policy.onAcceleration(1f, 1_000)
        policy.onAcceleration(24f, 1_300)
        policy.reset()
        assertFalse(policy.onAcceleration(9.8f, 20_000))
    }
}
