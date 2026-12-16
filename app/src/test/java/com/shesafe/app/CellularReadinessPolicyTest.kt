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
