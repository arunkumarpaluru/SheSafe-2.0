package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidFeaturePolicyRegressionTest {
    @Test fun safetyContactValidationRejectsInvalidPhoneNumbers() {
        assertTrue(EmergencyContactPolicy.validate("Alex", "123", emptyList()).error != null)
        assertTrue(EmergencyContactPolicy.validate("Alex", "+91 98765 43210", emptyList()).error == null)
    }

    @Test fun smsRetryNeverExceedsConfiguredRetryBudget() {
        assertTrue(SmsRetryPolicy.retryAllowed(0, 3))
        assertFalse(SmsRetryPolicy.retryAllowed(3, 3))
        assertFalse(SmsRetryPolicy.retryAllowed(-1, 3))
    }

    @Test fun smsStatusDoesNotClaimDeliveryWhileCallbacksArePending() {
        assertEquals(
            "Delivery report pending: 0 of 1 parts confirmed",
            SmsStatusPolicy.aggregate(listOf("Pending"), true)
        )
    }

    @Test fun readinessPolicyKeepsNetworkAndCarrierSmsSemanticsDistinct() {
        assertTrue(NetworkReadinessPolicy.Status.UNAVAILABLE.detail.contains("carrier SMS may still work"))
    }
}
