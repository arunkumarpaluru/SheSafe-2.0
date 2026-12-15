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
}
