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

    @Test fun duplicateHelpRequestsFromDifferentEntryPointsShareCooldown() {
        val firstRequestAt = 50000L
        assertEquals(true, EmergencyTriggerPolicy.shouldTrigger(firstRequestAt, 0L, 3000L))
        assertEquals(false, EmergencyTriggerPolicy.shouldTrigger(firstRequestAt + 1000L, firstRequestAt, 3000L))
        assertEquals(true, EmergencyTriggerPolicy.shouldTrigger(firstRequestAt + 3000L, firstRequestAt, 3000L))
    }

    @Test fun helpCooldownRejectsClockRollback() {
        assertEquals(false, EmergencyTriggerPolicy.shouldTrigger(49999L, 50000L, 3000L))
    }

    @Test fun pendingPermissionRequestBlocksAnotherHelpRequestEvenAfterCooldown() {
        assertEquals(false, EmergencyTriggerPolicy.shouldStartHelpRequest(60000L, 50000L, 3000L, true))
    }

    @Test fun helpRequestStartsWhenNoPermissionRequestIsPendingAndCooldownExpired() {
        assertEquals(true, EmergencyTriggerPolicy.shouldStartHelpRequest(53000L, 50000L, 3000L, false))
    }

    @Test fun helpRequestStillHonorsCooldownWithoutPendingPermissionRequest() {
        assertEquals(false, EmergencyTriggerPolicy.shouldStartHelpRequest(52000L, 50000L, 3000L, false))
    }

    @Test fun countdownDispatchRequiresActiveCountdownAndForegroundApp() {
        assertEquals(true, EmergencyTriggerPolicy.shouldDispatchCountdownSos(true, true))
        assertEquals(false, EmergencyTriggerPolicy.shouldDispatchCountdownSos(false, true))
        assertEquals(false, EmergencyTriggerPolicy.shouldDispatchCountdownSos(true, false))
        assertEquals(false, EmergencyTriggerPolicy.shouldDispatchCountdownSos(false, false))
    }

    @Test fun volumeGestureRequiresFivePressesWithinFourSeconds() {
        assertEquals(true, EmergencyTriggerPolicy.shouldTriggerGesture(5, 1000L, 4800L, 5, 4000L, 0L, 20000L))
        assertEquals(false, EmergencyTriggerPolicy.shouldTriggerGesture(4, 1000L, 2000L, 5, 4000L, 0L, 20000L))
        assertEquals(false, EmergencyTriggerPolicy.shouldTriggerGesture(5, 1000L, 5001L, 5, 4000L, 0L, 20000L))
    }

    @Test fun shakeGestureRequiresThreePeaksWithinWindow() {
        assertEquals(true, EmergencyTriggerPolicy.shouldTriggerGesture(3, 1000L, 3400L, 3, 2500L, 0L, 15000L))
        assertEquals(false, EmergencyTriggerPolicy.shouldTriggerGesture(2, 1000L, 2000L, 3, 2500L, 0L, 15000L))
    }

    @Test fun completedGestureIsBlockedDuringCooldown() {
        assertEquals(false, EmergencyTriggerPolicy.shouldTriggerGesture(5, 1000L, 3000L, 5, 4000L, 2000L, 20000L))
    }

    @Test fun gestureRejectsNonMonotonicEventTimeAndInvalidConfiguration() {
        assertEquals(false, EmergencyTriggerPolicy.shouldTriggerGesture(5, 3000L, 2000L, 5, 4000L, 0L, 20000L))
        assertEquals(false, EmergencyTriggerPolicy.shouldTriggerGesture(5, 1000L, 2000L, 0, 4000L, 0L, 20000L))
    }
}
