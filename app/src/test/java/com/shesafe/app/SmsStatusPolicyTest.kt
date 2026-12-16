package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Test

class SmsStatusPolicyTest {
    @Test fun allSentPartsReportCarrierSubmission() {
        assertEquals("Sent to carrier", SmsStatusPolicy.aggregate(listOf("OK", "OK"), false))
    }

    @Test fun deliveryStatusDoesNotClaimHumanAcknowledgment() {
        assertEquals("Delivered to recipient device (not human acknowledgment)", SmsStatusPolicy.aggregate(listOf("OK"), true))
    }

    @Test fun pendingDeliveryReportShowsConfirmedPartCount() {
        assertEquals("Delivery report pending: 1 of 2 parts confirmed", SmsStatusPolicy.aggregate(listOf("OK", "Pending"), true))
    }

    @Test fun failedPartsRemainPendingWhenOtherPartsAwaitRetry() {
        assertEquals("Pending: 1 of 3 parts confirmed; failed parts awaiting retry", SmsStatusPolicy.aggregate(listOf("OK", "FAILED", "Pending"), false))
    }

    @Test fun allFailedPartsReportFailure() {
        assertEquals("Failed: one or more SMS parts", SmsStatusPolicy.aggregate(listOf("FAILED", "FAILED"), false))
    }

    @Test fun failedDeliveryReceiptIsNotReportedAsSmsFailure() {
        assertEquals("Delivery report unavailable for one or more parts", SmsStatusPolicy.aggregate(listOf("FAILED"), true))
    }

    @Test fun mixedPendingAndFailedDeliveryReportsRemainPending() {
        assertEquals(
            "Delivery report pending: 0 of 2 parts confirmed",
            SmsStatusPolicy.aggregate(listOf("Pending", "FAILED"), true)
        )
    }

    @Test fun oversizedMultipartStatusListIsUnavailable() {
        assertEquals("Status unavailable", SmsStatusPolicy.aggregate(List(256) { "OK" }, false))
    }

    @Test fun emptyOrUnknownPartStateIsUnavailable() {
        assertEquals("Status unavailable", SmsStatusPolicy.aggregate(emptyList(), false))
        assertEquals("Status unavailable", SmsStatusPolicy.aggregate(listOf("OK", "UNKNOWN"), true))
    }
}

class SmsStatusPolicyAdditionalTests {
    @Test fun allPendingPartsRemainPendingWithoutInventingConfirmation() {
        assertEquals(
            "Pending: 0 of 2 parts confirmed",
            SmsStatusPolicy.aggregate(listOf("Pending", "Pending"), false)
        )
        assertEquals(
            "Delivery report pending: 0 of 2 parts confirmed",
            SmsStatusPolicy.aggregate(listOf("Pending", "Pending"), true)
        )
    }

    @Test fun acceptsMaximumSupportedMultipartStatusCount() {
        assertEquals("Sent to carrier", SmsStatusPolicy.aggregate(List(255) { "OK" }, false))
        assertEquals("Status unavailable", SmsStatusPolicy.aggregate(List(256) { "OK" }, false))
    }

    @Test fun allFailedSegmentsNeverAppearAsSentOrDelivered() {
        assertEquals("Failed: one or more SMS parts", SmsStatusPolicy.aggregate(listOf("FAILED", "FAILED"), false))
        assertEquals("Delivery report unavailable for one or more parts", SmsStatusPolicy.aggregate(listOf("FAILED", "FAILED"), true))
    }

}
