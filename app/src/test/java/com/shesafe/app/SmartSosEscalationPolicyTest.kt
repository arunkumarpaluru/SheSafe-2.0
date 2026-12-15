package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartSosEscalationPolicyTest {
    @Test fun choosesFirstAvailableBackupWithoutFallingBackToPrimary() {
        assertEquals("backup-one", SmartSosEscalation.nextRecipient(listOf("primary", "backup-one", "backup-two")))
        assertEquals("backup-two", SmartSosEscalation.nextRecipient(listOf("primary", "", "backup-two")))
        assertEquals("backup", SmartSosEscalation.nextRecipient(listOf("primary", "  ", " backup ")))
        assertNull(SmartSosEscalation.nextRecipient(listOf("primary", "", " ")))
        assertNull(SmartSosEscalation.nextRecipient(listOf("primary")))
        assertNull(SmartSosEscalation.nextRecipient(emptyList()))
    }

    @Test fun schedulingRequiresEnabledOptInAndValidEventUuid() {
        assertTrue(SmartSosEscalation.isValidEventId("123e4567-e89b-42d3-a456-426614174000"))
        assertFalse(SmartSosEscalation.isValidEventId(""))
        assertFalse(SmartSosEscalation.isValidEventId("not-a-uuid"))
        assertFalse(SmartSosEscalation.isValidEventId("123e4567-e89b-02d3-a456-426614174000"))
        assertTrue(SmartSosEscalation.shouldEnqueue("123e4567-e89b-42d3-a456-426614174000", true))
        assertFalse(SmartSosEscalation.shouldEnqueue("123e4567-e89b-42d3-a456-426614174000", false))
        assertFalse(SmartSosEscalation.shouldEnqueue("not-a-uuid", true))
    }

    @Test fun workerRevalidationRejectsOptOutDeletionAcknowledgementAndRecipientChanges() {
        val contacts = listOf("primary", "backup-one", "backup-two")
        assertTrue(SmartSosEscalation.shouldContinueWorker(true, true, false, contacts, "backup-one"))
        assertFalse(SmartSosEscalation.shouldContinueWorker(false, true, false, contacts, "backup-one"))
        assertFalse(SmartSosEscalation.shouldContinueWorker(true, false, false, contacts, "backup-one"))
        assertFalse(SmartSosEscalation.shouldContinueWorker(true, true, true, contacts, "backup-one"))
        assertFalse(SmartSosEscalation.shouldContinueWorker(true, true, false, contacts, "backup-two"))
        assertFalse(SmartSosEscalation.shouldContinueWorker(true, true, false, listOf("primary"), "backup-one"))
    }

    @Test fun notificationGateRejectsDisabledMissingAcknowledgedOrChangedRecipient() {
        assertTrue(SmartSosEscalation.shouldKeepNotification(true, true, false, true))
        assertFalse(SmartSosEscalation.shouldKeepNotification(false, true, false, true))
        assertFalse(SmartSosEscalation.shouldKeepNotification(true, false, false, true))
        assertFalse(SmartSosEscalation.shouldKeepNotification(true, true, true, true))
        assertFalse(SmartSosEscalation.shouldKeepNotification(true, true, false, false))
    }

    @Test fun acknowledgedEventsNeverQualifyForEscalation() {
        assertFalse(SmartSosEscalation.shouldOfferEscalation(true, true, 2, true))
    }

    @Test fun onlyOffersEscalationForEnabledUnacknowledgedEventsWithAnotherContact() {
        assertTrue(SmartSosEscalation.shouldOfferEscalation(true, false, 2, true))
        assertFalse(SmartSosEscalation.shouldOfferEscalation(false, false, 2, true))
        assertFalse(SmartSosEscalation.shouldOfferEscalation(true, true, 2, true))
        assertFalse(SmartSosEscalation.shouldOfferEscalation(true, false, 1, true))
        assertFalse(SmartSosEscalation.shouldOfferEscalation(true, false, 2, false))
    }
    @Test fun backupRecipientSelectionTrimsAndRejectsWhitespaceOnlyValues() {
        assertEquals("backup", SmartSosEscalation.nextRecipient(listOf("primary", "  ", " backup  ")))
        assertNull(SmartSosEscalation.nextRecipient(listOf("primary", " ", "\\t")))
    }
    @Test fun backupSelectionNeverReturnsPrimaryEvenWhenItIsTheOnlyContact() {
        assertNull(SmartSosEscalation.nextRecipient(listOf("primary")))
        assertEquals("second", SmartSosEscalation.nextRecipient(listOf("primary", "second", "third")))
    }

    @Test fun workerRejectsBlankExpectedBackupRecipient() {
        assertFalse(SmartSosEscalation.shouldContinueWorker(true, true, false, listOf("primary", "backup"), ""))
    }

    @Test fun selectedBackupPhoneHasNoSurroundingWhitespace() {
        assertEquals("backup", SmartSosEscalation.nextRecipient(listOf("primary", "  backup  ")))
    }

    @Test fun oneSavedContactNeverQualifiesForBackupEscalation() {
        assertFalse(SmartSosEscalation.shouldOfferForContacts(true, false, listOf("primary"), true))
    }

    @Test fun workerPolicyOnlyUsesExplicitReviewedAcknowledgementInput() {
        assertTrue(SmartSosEscalation.shouldContinueWorker(true, true, false, listOf("primary", "backup"), "backup"))
        assertFalse(SmartSosEscalation.shouldContinueWorker(true, true, true, listOf("primary", "backup"), "backup"))
    }

    @Test fun notificationGateRejectsRecipientNoLongerValid() {
        assertFalse(SmartSosEscalation.shouldKeepNotification(true, true, false, false))
    }

}
