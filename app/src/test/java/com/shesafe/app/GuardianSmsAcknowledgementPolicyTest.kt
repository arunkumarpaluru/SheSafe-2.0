package com.shesafe.app

import org.junit.Assert.*
import org.junit.Test

class GuardianSmsAcknowledgementPolicyTest {
    private val eventId = "123e4567-e89b-12d3-a456-426614174000"

    @Test fun parsesOnlyExplicitSafeCommand() {
        assertEquals(eventId, GuardianSmsAcknowledgementPolicy.parseEventId("SAFE $eventId"))
        assertEquals(eventId, GuardianSmsAcknowledgementPolicy.parseEventId("safe $eventId"))
        assertNull(GuardianSmsAcknowledgementPolicy.parseEventId("I'm safe"))
        assertNull(GuardianSmsAcknowledgementPolicy.parseEventId("SAFE"))
        assertNull(GuardianSmsAcknowledgementPolicy.parseEventId("SAFE $eventId please"))
        assertNull(GuardianSmsAcknowledgementPolicy.parseEventId("SAFE not-an-event-id"))
    }

    @Test fun parsesMultipartSafeCommandOnlyAfterJoiningOrderedSegments() {
        assertEquals(eventId, GuardianSmsAcknowledgementPolicy.parseMultipartEventId(listOf("SA", "FE ", eventId.take(12), eventId.drop(12))))
        assertNull(GuardianSmsAcknowledgementPolicy.parseMultipartEventId(listOf("SAFE ", eventId, " extra")))
        assertNull(GuardianSmsAcknowledgementPolicy.parseMultipartEventId(emptyList()))
    }

    @Test fun incomingSmsDoesNotOverwriteExistingAcknowledgement() {
        assertTrue(GuardianSmsAcknowledgementPolicy.shouldRecordIncoming(null))
        assertTrue(GuardianSmsAcknowledgementPolicy.shouldRecordIncoming(""))
        assertFalse(GuardianSmsAcknowledgementPolicy.shouldRecordIncoming("user_entered"))
        assertFalse(GuardianSmsAcknowledgementPolicy.shouldRecordIncoming("incoming_sms"))
    }

    @Test fun senderMustMatchSavedContact() {
        assertTrue(GuardianSmsAcknowledgementPolicy.isSavedRecipient("+91 98765-43210", listOf("+919876543210")))
        assertFalse(GuardianSmsAcknowledgementPolicy.isSavedRecipient("+91 98765-43211", listOf("+919876543210")))
        assertFalse(GuardianSmsAcknowledgementPolicy.isSavedRecipient("", listOf("+919876543210")))
    }

    @Test fun onlyInAppUserReviewedResponseSuppressesEscalation() {
        assertTrue(GuardianSmsAcknowledgementPolicy.isUserReviewedAcknowledgement("user_entered"))
        assertFalse(GuardianSmsAcknowledgementPolicy.isUserReviewedAcknowledgement("incoming_sms"))
        assertFalse(GuardianSmsAcknowledgementPolicy.isUserReviewedAcknowledgement(null))
        assertFalse(GuardianSmsAcknowledgementPolicy.isUserReviewedAcknowledgement("unknown"))
    }
}
