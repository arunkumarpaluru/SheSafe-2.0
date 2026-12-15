package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocationProviderPolicyTest {
    @Test
    fun prefersGpsWhenFinePermissionAndGpsAreAvailable() {
        assertEquals(
            LocationProviderPolicy.Provider.GPS,
            LocationProviderPolicy.select(true, true, true, true)
        )
    }

    @Test
    fun fallsBackToNetworkWhenGpsIsDisabledEvenWithFinePermission() {
        assertEquals(
            LocationProviderPolicy.Provider.NETWORK,
            LocationProviderPolicy.select(true, false, true, true)
        )
    }

    @Test
    fun usesNetworkWithCoarsePermission() {
        assertEquals(
            LocationProviderPolicy.Provider.NETWORK,
            LocationProviderPolicy.select(false, true, true, true)
        )
    }

    @Test
    fun returnsNoProviderWhenNoPermittedProviderIsEnabled() {
        assertNull(LocationProviderPolicy.select(true, false, false, true))
        assertNull(LocationProviderPolicy.select(false, true, true, false))
        assertNull(LocationProviderPolicy.select(false, false, false, false))
    }
    @Test fun gpsIsNotSelectedWithoutFinePermission() {
        assertNull(LocationProviderPolicy.select(false, true, false, false))
    }

    @Test fun finePermissionAndGpsTakePrecedenceOverNetwork() {
        assertEquals(LocationProviderPolicy.Provider.GPS, LocationProviderPolicy.select(true, true, true, true))
    }

    @Test fun coarsePermissionNeedsEnabledNetworkProvider() {
        assertEquals(LocationProviderPolicy.Provider.NETWORK, LocationProviderPolicy.select(false, true, true, true))
        assertNull(LocationProviderPolicy.select(false, true, true, false))
    }

    @Test fun returnsNullWhenBothProvidersAreDisabled() {
        assertNull(LocationProviderPolicy.select(true, false, true, false))
    }

}
