package com.shesafe.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmergencyDrillPolicyTest {
    @Test fun requiresContactsPrimaryAndAtLeastOneCommunicationRoute() {
        val ready = EmergencyDrillPolicy.evaluate(2, 1, true, false, false, false)
        assertTrue(EmergencyDrillPolicy.coreReady(ready))
    }

    @Test fun noContactsOrPrimaryPreventsCoreReadiness() {
        assertFalse(EmergencyDrillPolicy.coreReady(EmergencyDrillPolicy.evaluate(0, 0, true, true, true, true)))
        assertFalse(EmergencyDrillPolicy.coreReady(EmergencyDrillPolicy.evaluate(2, 0, true, true, true, true)))
        assertFalse(EmergencyDrillPolicy.coreReady(EmergencyDrillPolicy.evaluate(2, 2, true, true, true, true)))
    }

    @Test fun communicationRouteIsRequiredButLocationAndNotificationsAreOptional() {
        assertFalse(EmergencyDrillPolicy.coreReady(EmergencyDrillPolicy.evaluate(1, 1, false, false, true, true)))
        val checks = EmergencyDrillPolicy.evaluate(1, 1, false, true, false, false)
        assertTrue(EmergencyDrillPolicy.coreReady(checks))
        assertFalse(checks.first { it.label == "Location sharing" }.required)
        assertFalse(checks.first { it.label == "Notifications" }.required)
    }
}
