package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Test

class EmergencyTriggerPolicyTest {
    @Test fun firstHardwareTriggerIsAllowed() {
        assertEquals(true, EmergencyTriggerPolicy.shouldTrigger(1000L, 0L, 15000L))
    }

    @Test fun duplicateHardwareTriggerInsideCooldownIsBlocked() {
        assertEquals(false, EmergencyTriggerPolicy.shouldTrigger(20000L, 10000L, 15000L))
    }

    @Test fun triggerIsAllowedAtCooldownBoundary() {
        assertEquals(true, EmergencyTriggerPolicy.shouldTrigger(25000L, 10000L, 15000L))
    }

    @Test fun triggerIsBlockedWhenClockMovesBackward() {
        assertEquals(false, EmergencyTriggerPolicy.shouldTrigger(9000L, 10000L, 15000L))
    }

    @Test fun negativeCooldownIsRejected() {
        assertEquals(false, EmergencyTriggerPolicy.shouldTrigger(20000L, 10000L, -1L))
    }

    @Test fun zeroCooldownAllowsImmediateSubsequentTrigger() {
        assertEquals(true, EmergencyTriggerPolicy.shouldTrigger(10000L, 10000L, 0L))
    }
}
