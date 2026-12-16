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

    @Test fun negativeCurrentTimeIsRejected() {
        assertEquals(false, EmergencyTriggerPolicy.shouldTrigger(-1L, 0L, 0L))
        assertEquals(false, EmergencyTriggerPolicy.shouldTrigger(-1L, -2L, 0L))
    }

    @Test fun negativeCooldownIsRejected() {
        assertEquals(false, EmergencyTriggerPolicy.shouldTrigger(20000L, 10000L, -1L))
    }

    @Test fun zeroCooldownAllowsImmediateSubsequentTrigger() {
        assertEquals(true, EmergencyTriggerPolicy.shouldTrigger(10000L, 10000L, 0L))
    }

    @Test fun duplicateHelpRequestsFromDifferentEntryPointsShareCooldown() {
        val firstRequestAt = 50000L
        assertEquals(true, EmergencyTriggerPolicy.shouldTrigger(firstRequestAt, 0L, 3000L))
        assertEquals(false, EmergencyTriggerPolicy.shouldTrigger(firstRequestAt + 1000L, firstRequestAt, 3000L))
        assertEquals(true, EmergencyTriggerPolicy.shouldTrigger(firstRequestAt + 3000L, firstRequestAt, 3000L))
    }

    @Test fun helpCooldownRejectsClockRollback() {
        assertEquals(false, EmergencyTriggerPolicy.shouldTrigger(49999L, 50000L, 3000L))
    }
}

class EmergencyTriggerPolicyAdditionalTests {
    @Test fun extremeMonotonicClockValuesDoNotOverflowCooldownCalculation() {
        assertEquals(false, EmergencyTriggerPolicy.shouldTrigger(Long.MAX_VALUE, 1L, Long.MAX_VALUE))
        assertEquals(true, EmergencyTriggerPolicy.shouldTrigger(Long.MAX_VALUE, 0L, Long.MAX_VALUE))
    }

}
