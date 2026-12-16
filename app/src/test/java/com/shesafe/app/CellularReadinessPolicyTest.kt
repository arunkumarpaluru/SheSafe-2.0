package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Test

class CellularReadinessPolicyTest {
    @Test fun airplaneModeTakesPriorityOverHardware() {
        assertEquals(CellularReadinessPolicy.Status.AIRPLANE_MODE, CellularReadinessPolicy.assess(true, true, true))
    }

    @Test fun unknownAirplaneModeStatusFailsClosedEvenWithHardware() {
        assertEquals(CellularReadinessPolicy.Status.AIRPLANE_MODE_UNKNOWN, CellularReadinessPolicy.assess(null, true, true))
    }

    @Test fun unknownAirplaneModeStatusTakesPriorityOverMissingHardware() {
        assertEquals(CellularReadinessPolicy.Status.AIRPLANE_MODE_UNKNOWN, CellularReadinessPolicy.assess(null, false, false))
    }

    @Test fun unknownAirplaneModeFailsClosedForEveryHardwareCombination() {
        assertEquals(CellularReadinessPolicy.Status.AIRPLANE_MODE_UNKNOWN, CellularReadinessPolicy.assess(null, false, true))
        assertEquals(CellularReadinessPolicy.Status.AIRPLANE_MODE_UNKNOWN, CellularReadinessPolicy.assess(null, true, false))
    }

    @Test fun airplaneModeOverridesEveryHardwareCombination() {
        assertEquals(CellularReadinessPolicy.Status.AIRPLANE_MODE, CellularReadinessPolicy.assess(true, false, false))
        assertEquals(CellularReadinessPolicy.Status.AIRPLANE_MODE, CellularReadinessPolicy.assess(true, true, false))
        assertEquals(CellularReadinessPolicy.Status.AIRPLANE_MODE, CellularReadinessPolicy.assess(true, false, true))
    }

    @Test fun noTelephonyHardwareIsUnavailable() {
        assertEquals(CellularReadinessPolicy.Status.NO_TELEPHONY, CellularReadinessPolicy.assess(false, false, false))
    }

    @Test fun smsOnlyHardwareIsIdentified() {
        assertEquals(CellularReadinessPolicy.Status.SMS_ONLY, CellularReadinessPolicy.assess(false, true, false))
    }

    @Test fun callingOnlyHardwareIsIdentified() {
        assertEquals(CellularReadinessPolicy.Status.CALL_ONLY, CellularReadinessPolicy.assess(false, false, true))
    }

    @Test fun bothTelephonyCapabilitiesAreIdentified() {
        assertEquals(CellularReadinessPolicy.Status.AVAILABLE, CellularReadinessPolicy.assess(false, true, true))
    }
}

class CellularReadinessPolicyAdditionalTests {
    @Test fun detectedHardwareDoesNotClaimSimOrCarrierAvailability() {
        assertEquals(
            true,
            CellularReadinessPolicy.Status.AVAILABLE.detail.contains("active SIM, carrier service")
        )
        assertEquals(
            true,
            CellularReadinessPolicy.Status.SMS_ONLY.detail.contains("active SIM and network service")
        )
    }

    @Test fun unknownAirplaneModeNeverClaimsCellularReadiness() {
        assertEquals(
            CellularReadinessPolicy.Status.AIRPLANE_MODE_UNKNOWN,
            CellularReadinessPolicy.assess(null, true, true)
        )
    }

}
