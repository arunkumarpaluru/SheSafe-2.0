package com.shesafe.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardianSharePurposePolicyTest {
    @Test fun journeyShareIsRevokedOnCheckIn() {
        assertTrue(GuardianSharePurposePolicy.shouldRevokeOnJourneyCheckIn("JOURNEY"))
    }

    @Test fun unknownOrMissingPurposeFailsClosed() {
        assertTrue(GuardianSharePurposePolicy.shouldRevokeOnJourneyCheckIn(null))
        assertTrue(GuardianSharePurposePolicy.shouldRevokeOnJourneyCheckIn("UNKNOWN"))
        assertTrue(GuardianSharePurposePolicy.shouldRevokeOnJourneyCheckIn(""))
    }

    @Test fun independentlyManagedSosAndManualSharesArePreserved() {
        assertFalse(GuardianSharePurposePolicy.shouldRevokeOnJourneyCheckIn("SOS"))
        assertFalse(GuardianSharePurposePolicy.shouldRevokeOnJourneyCheckIn("MANUAL"))
    }
}
