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

    @Test fun escalationRequiresAUsableBackupRecipient() {
        assertTrue(SmartSosEscalation.shouldOfferForContacts(true, false, listOf("primary", "backup"), true))
        assertTrue(SmartSosEscalation.shouldOfferForContacts(true, false, listOf("primary", "", "backup"), true))
        assertFalse(SmartSosEscalation.shouldOfferForContacts(true, false, listOf("primary", "", "  "), true))
        assertFalse(SmartSosEscalation.shouldOfferForContacts(true, true, listOf("primary", "backup"), true))
        assertFalse(SmartSosEscalation.shouldOfferForContacts(true, false, listOf("primary", "backup"), false))
        assertFalse(SmartSosEscalation.shouldOfferForContacts(false, false, listOf("primary", "backup"), true))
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
