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

    @Test fun rejectsMalformedPhoneNumbersInsteadOfNormalizingThem() {
        val recipients = listOf("+919876543210")
        assertFalse(GuardianAcknowledgementPolicy.isEventRecipient("++91 98765 43210", recipients))
        assertFalse(GuardianAcknowledgementPolicy.isEventRecipient("91+9876543210", recipients))
        assertFalse(GuardianAcknowledgementPolicy.isEventRecipient("call +91 98765 43210", recipients))
        assertFalse(GuardianAcknowledgementPolicy.isEventRecipient("123", recipients))
    }

    @Test fun phoneMatchingUsesAsciiDigitsAndIgnoresAllowedSeparators() {
        assertTrue(GuardianAcknowledgementPolicy.isEventRecipient(
            "+91 (98765)-43210", listOf("+919876543210")
        ))
        assertFalse(GuardianAcknowledgementPolicy.isEventRecipient(
            "＋９１ ９８７６５ ４３２１０", listOf("+919876543210")
        ))
        assertFalse(GuardianAcknowledgementPolicy.isEventRecipient(
            "٩١ ٩٨٧٦٥ ٤٣٢١٠", listOf("+919876543210")
        ))
    }

    @Test fun rejectsBlankPhoneAndBlankReply() {
        val recipients = listOf("+919876543210")
        assertFalse(GuardianAcknowledgementPolicy.isValidReply("", "I'm safe", recipients))
        assertFalse(GuardianAcknowledgementPolicy.isValidReply("+919876543210", "  ", recipients))
    }

    @Test fun rejectsControlCharactersInGuardianReplies() {
        assertFalse(
            GuardianAcknowledgementPolicy.isValidReply(
                "+919876543210",
                "I'm safe\u0000",
                listOf("+919876543210")
            )
        )
    }

    @Test fun rejectsBidirectionalAndZeroWidthFormattingCharactersInReplies() {
        val recipients = listOf("+919876543210")
        assertFalse(GuardianAcknowledgementPolicy.isValidReply(
            "+919876543210", "I'm safe\u202E", recipients
        ))
        assertFalse(GuardianAcknowledgementPolicy.isValidReply(
            "+919876543210", "I'm\u200Bs safe", recipients
        ))
        assertTrue(GuardianAcknowledgementPolicy.isValidReply(
            "+919876543210", "I'm safe\nI will call soon.", recipients
        ))
    }

    @Test fun rejectsRepliesLongerThanFiveHundredCharacters() {
        assertFalse(
            GuardianAcknowledgementPolicy.isValidReply(
                "+919876543210",
                "x".repeat(501),
                listOf("+919876543210")
            )
        )
    }

    @Test fun acceptsBoundedReplyFromAnEventRecipient() {
        assertTrue(
            GuardianAcknowledgementPolicy.isValidReply(
                "+919876543210",
                "I'm safe and have received your alert.",
                listOf("+919876543210")
            )
        )
    }
}

class GuardianAcknowledgementPolicyAdditionalTests {
    @Test fun acceptsReplyAtTheFiveHundredCharacterLimit() {
        assertTrue(
            GuardianAcknowledgementPolicy.isValidReply(
                "+919876543210",
                "x".repeat(500),
                listOf("+919876543210")
            )
        )
    }

    @Test fun replyLengthLimitCountsUnicodeCodePoints() {
        val recipient = listOf("+919876543210")
        assertTrue(GuardianAcknowledgementPolicy.isValidReply(
            "+919876543210", "😀".repeat(500), recipient
        ))
        assertFalse(GuardianAcknowledgementPolicy.isValidReply(
            "+919876543210", "😀".repeat(501), recipient
        ))
    }

    @Test fun rejectsSupplementaryUnicodeFormatControlsInGuardianReplies() {
        val supplementaryFormat = String(Character.toChars(0xE0001))
        assertFalse(GuardianAcknowledgementPolicy.isValidReply(
            "+919876543210", "I'm safe$supplementaryFormat", listOf("+919876543210")
        ))
    }
    @Test fun guardianPhoneNormalizationAcceptsSevenToFifteenDigitsOnly() {
        assertEquals("1234567", GuardianAcknowledgementPolicy.normalizePhone("1234567"))
        assertEquals("+123456789012345", GuardianAcknowledgementPolicy.normalizePhone("+123456789012345"))
        assertEquals("", GuardianAcknowledgementPolicy.normalizePhone("123456"))
        assertEquals("", GuardianAcknowledgementPolicy.normalizePhone("1234567890123456"))
    }

    @Test fun acceptsPhoneNumbersAtBothDigitCountBoundaries() {
        assertTrue(GuardianAcknowledgementPolicy.normalizePhone("1234567") == "1234567")
        assertTrue(GuardianAcknowledgementPolicy.normalizePhone("123456789012345") == "123456789012345")
        assertTrue(GuardianAcknowledgementPolicy.normalizePhone("123456") == "")
        assertTrue(GuardianAcknowledgementPolicy.normalizePhone("1234567890123456") == "")
    }

}
