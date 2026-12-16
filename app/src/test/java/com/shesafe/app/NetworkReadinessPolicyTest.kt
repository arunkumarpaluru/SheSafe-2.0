package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Test

class NetworkReadinessPolicyTest {
    @Test fun validatedInternetIsConnected() {
        assertEquals(NetworkReadinessPolicy.Status.CONNECTED, NetworkReadinessPolicy.assess(true, true, false))
    }

    @Test fun validatedFlagWithoutInternetCapabilityIsUnavailable() {
        assertEquals(NetworkReadinessPolicy.Status.UNAVAILABLE, NetworkReadinessPolicy.assess(false, true, false))
    }

    @Test fun unvalidatedInternetCapabilityIsLimited() {
        assertEquals(NetworkReadinessPolicy.Status.LIMITED, NetworkReadinessPolicy.assess(true, false, false))
    }

    @Test fun captivePortalRequestsSignIn() {
        assertEquals(NetworkReadinessPolicy.Status.SIGN_IN_REQUIRED, NetworkReadinessPolicy.assess(true, false, true))
    }

    @Test fun missingInternetCapabilityIsUnavailable() {
        assertEquals(NetworkReadinessPolicy.Status.UNAVAILABLE, NetworkReadinessPolicy.assess(false, false, false))
    }

    @Test fun validatedStatusTakesPrecedenceOverCaptivePortalFlag() {
        assertEquals(NetworkReadinessPolicy.Status.CONNECTED, NetworkReadinessPolicy.assess(true, true, true))
    }

    @Test fun noNetworkCapabilitiesAreUnavailable() {
        assertEquals(NetworkReadinessPolicy.Status.UNAVAILABLE, NetworkReadinessPolicy.assess(false, false, false))
    }

    @Test fun captivePortalIsRecognizedEvenWithoutInternetCapabilityFlag() {
        assertEquals(NetworkReadinessPolicy.Status.SIGN_IN_REQUIRED, NetworkReadinessPolicy.assess(false, false, true))
    }
}

class NetworkReadinessPolicyAdditionalTests {
    @Test fun limitedInternetDoesNotImplyCarrierSmsIsUnavailable() {
        assertEquals(
            true,
            NetworkReadinessPolicy.Status.LIMITED.detail.contains("carrier SMS may still work")
        )
        assertEquals(
            true,
            NetworkReadinessPolicy.Status.UNAVAILABLE.detail.contains("carrier SMS may still work")
        )
    }

}
