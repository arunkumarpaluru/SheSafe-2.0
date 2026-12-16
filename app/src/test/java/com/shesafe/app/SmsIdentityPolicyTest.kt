package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmsIdentityPolicyTest {
    @Test fun recipientTokenIsStableSha256Hex() {
        val first = SmsIdentityPolicy.recipientToken("+919876543210")
        assertEquals(64, first.length)
        assertTrue(first.matches(Regex("^[0-9a-f]{64}$")))
        assertEquals("f3a47ce5ce3d4ca8ad15225a245b2759022f79489f5c62719b8c9490f7aab90e", first)
        assertEquals(first, SmsIdentityPolicy.recipientToken("+919876543210"))
    }

    @Test fun distinctRecipientsHaveDistinctTokens() {
        assertNotEquals(
            SmsIdentityPolicy.recipientToken("9876543210"),
            SmsIdentityPolicy.recipientToken("9876543211")
        )
    }

    @Test fun callbackIdentityIncludesFullRecipientTokenAndSegmentAttempt() {
        val value = SmsIdentityPolicy.callbackData("event-1", "9876543210", 2, 1, "sent")
        assertTrue(value.startsWith("shesafe://sms-callback/event-1/"))
        assertTrue(value.contains(SmsIdentityPolicy.recipientToken("9876543210")))
        assertTrue(value.endsWith("/2/1/sent"))
    }

    @Test fun retryWorkNamesDoNotEmbedPhoneNumbers() {
        val phone = "+919876543210"
        val value = SmsIdentityPolicy.uniqueRetryWorkName("event-1", phone, 1)
        assertTrue(value.contains(SmsIdentityPolicy.recipientToken(phone)))
        assertTrue(!value.contains(phone))
    }

    @Test fun callbackUrisDoNotEmbedRawRecipientNumbers() {
        val phone = "+919876543210"
        val callback = SmsIdentityPolicy.callbackData("event-1", phone, 0, 0, "sent")
        assertTrue(!callback.contains(phone))
        assertTrue(!callback.contains("9876543210"))
        assertTrue(callback.contains(SmsIdentityPolicy.recipientToken(phone)))
    }
}

class SmsIdentityPolicyAdditionalTests {
    @Test fun callbackUrisRemainDistinctAcrossEveryPendingIntentDimension() {
        val base = SmsIdentityPolicy.callbackData("event-1", "9876543210", 0, 0, "sent")
        val variants = listOf(
            SmsIdentityPolicy.callbackData("event-2", "9876543210", 0, 0, "sent"),
            SmsIdentityPolicy.callbackData("event-1", "9876543211", 0, 0, "sent"),
            SmsIdentityPolicy.callbackData("event-1", "9876543210", 1, 0, "sent"),
            SmsIdentityPolicy.callbackData("event-1", "9876543210", 0, 1, "sent"),
            SmsIdentityPolicy.callbackData("event-1", "9876543210", 0, 0, "delivered")
        )
        assertEquals(variants.size, variants.toSet().size)
        assertTrue(variants.none { it == base })
    }

    @Test fun retryWorkNamesSeparateRecipientsEventsAndAttempts() {
        val phone = "+919876543210"
        val base = SmsIdentityPolicy.uniqueRetryWorkName("event-1", phone, 0)
        assertNotEquals(base, SmsIdentityPolicy.uniqueRetryWorkName("event-2", phone, 0))
        assertNotEquals(base, SmsIdentityPolicy.uniqueRetryWorkName("event-1", "+919876543211", 0))
        assertNotEquals(base, SmsIdentityPolicy.uniqueRetryWorkName("event-1", phone, 1))
    }

    @Test fun callbackIdentitySeparatesSentAndDeliveryReports() {
        val sent = SmsIdentityPolicy.callbackData("event-1", "+919876543210", 0, 1, "sent")
        val delivered = SmsIdentityPolicy.callbackData("event-1", "+919876543210", 0, 1, "delivered")
        assertNotEquals(sent, delivered)
    }

}
