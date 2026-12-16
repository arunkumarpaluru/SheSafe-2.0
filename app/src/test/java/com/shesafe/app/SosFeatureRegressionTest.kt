package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SosFeatureRegressionTest {
    @Test fun firstSosTriggerIsAllowed() {
        assertTrue(EmergencyTriggerPolicy.shouldTrigger(10_000L, 0L, 5_000L))
    }

    @Test fun duplicateSosTriggerIsBlockedDuringCooldown() {
        assertFalse(EmergencyTriggerPolicy.shouldTrigger(12_000L, 10_000L, 5_000L))
    }

    @Test fun sosTriggerIsAllowedAtCooldownBoundary() {
        assertTrue(EmergencyTriggerPolicy.shouldTrigger(15_000L, 10_000L, 5_000L))
    }

    @Test fun clockRollbackAndNegativeCooldownAreRejected() {
        assertFalse(EmergencyTriggerPolicy.shouldTrigger(9_000L, 10_000L, 5_000L))
        assertFalse(EmergencyTriggerPolicy.shouldTrigger(10_000L, 10_000L, -1L))
    }

    @Test fun onlyMissingSmsAndCallPermissionsAreReported() {
        assertEquals(
            listOf("SEND_SMS"),
            EmergencyPermissionPolicy.missingCriticalPermissions(false, true, "SEND_SMS", "CALL_PHONE")
        )
        assertEquals(
            emptyList<String>(),
            EmergencyPermissionPolicy.missingCriticalPermissions(true, true, "SEND_SMS", "CALL_PHONE")
        )
    }
}
