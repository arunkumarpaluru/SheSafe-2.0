package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Test

class OfflineFirstRegressionTest {
    @Test fun airplaneModeOrNoNetworkDoesNotClaimInternetConnectivity() {
        assertEquals(
            NetworkReadinessPolicy.Status.UNAVAILABLE,
            NetworkReadinessPolicy.assess(false, false, false)
        )
    }

    @Test fun captivePortalIsReportedAsSignInRequired() {
        assertEquals(
            NetworkReadinessPolicy.Status.SIGN_IN_REQUIRED,
            NetworkReadinessPolicy.assess(true, false, true)
        )
    }

    @Test fun unvalidatedNetworkIsNotReportedAsFullyConnected() {
        assertEquals(
            NetworkReadinessPolicy.Status.LIMITED,
            NetworkReadinessPolicy.assess(true, false, false)
        )
    }

    @Test fun validatedInternetIsReportedConnected() {
        assertEquals(
            NetworkReadinessPolicy.Status.CONNECTED,
            NetworkReadinessPolicy.assess(true, true, false)
        )
    }
}
