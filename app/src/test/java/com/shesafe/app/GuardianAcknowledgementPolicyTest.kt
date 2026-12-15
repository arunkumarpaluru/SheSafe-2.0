package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardianAcknowledgementPolicyTest {
    @Test fun acceptsOnlyPhoneNumbersAssociatedWithTheEvent() {
        assertTrue(GuardianAcknowledgementPolicy.isEventRecipient("+91 98765-43210", listOf("+919876543210")))
        assertFalse(GuardianAcknowledgementPolicy.isEventRecipient("+91 98765-43211", listOf("+919876543210")))
    }

    @Test fun normalizesSupportedFormattingAndKeepsOneLeadingPlus() {
        assertEquals("+919876543210", GuardianAcknowledgementPolicy.normalizePhone("  +91 (987) 65-43210 "))
        assertEquals("919876543210", GuardianAcknowledgementPolicy.normalizePhone("91 98765 43210"))
        assertEquals("", GuardianAcknowledgementPolicy.normalizePhone("91+98765+43210"))
        assertEquals("", GuardianAcknowledgementPolicy.normalizePhone("++91 98765 43210"))
        assertEquals("", GuardianAcknowledgementPolicy.normalizePhone("+91/9876543210"))
        assertEquals("", GuardianAcknowledgementPolicy.normalizePhone(" + - ( ) "))
    }

    @Test fun rejectsUnicodeDigitsInsteadOfMatchingAnAsciiContact() {
        assertEquals("", GuardianAcknowledgementPolicy.normalizePhone("+９１９８７６５４３２１０"))
        assertEquals("", GuardianAcknowledgementPolicy.normalizePhone("+91 98765 ４３２１０"))
        assertFalse(GuardianAcknowledgementPolicy.isEventRecipient("+９１９８７６５４３２１０", listOf("+919876543210")))
    }

    @Test fun rejectsBlankPhoneAndBlankReply() {
        val recipients = listOf("+919876543210")
        assertFalse(GuardianAcknowledgementPolicy.isValidReply("", "I'm safe", recipients))
        assertFalse(GuardianAcknowledgementPolicy.isValidReply("+919876543210", "  ", recipients))
    }

    @Test fun rejectsRepliesLongerThanFiveHundredCharacters() {
        assertFalse(GuardianAcknowledgementPolicy.isValidReply("+919876543210", "x".repeat(501), listOf("+919876543210")))
    }

    @Test fun acceptsBoundedReplyFromAnEventRecipient() {
        assertTrue(GuardianAcknowledgementPolicy.isValidReply("+919876543210", "I'm safe and have received your alert.", listOf("+919876543210")))
    }
    @Test fun rejectsPhoneWithAdditionalTrailingDigits() {
        assertFalse(GuardianAcknowledgementPolicy.isEventRecipient("+9198765432109", listOf("+919876543210")))
    }

    @Test fun normalizesAsciiDigitsWithoutChangingTheirOrder() {
        assertEquals("+1234567890", GuardianAcknowledgementPolicy.normalizePhone("+1 (234) 567-890"))
    }

    @Test fun acceptsReplyAtFiveHundredCharacterLimit() {
        assertTrue(GuardianAcknowledgementPolicy.isValidReply("+919876543210", "x".repeat(500), listOf("+919876543210")))
    }

    @Test fun rejectsPhoneWithSlashOrCommaFormatting() {
        assertEquals("", GuardianAcknowledgementPolicy.normalizePhone("+91/9876543210"))
        assertEquals("", GuardianAcknowledgementPolicy.normalizePhone("+91,9876543210"))
    }

    @Test fun rejectsReplyOneCharacterOverMaximum() {
        assertFalse(GuardianAcknowledgementPolicy.isValidReply("+919876543210", "x".repeat(501), listOf("+919876543210")))
    }

}
