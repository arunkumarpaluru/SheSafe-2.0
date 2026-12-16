package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmergencyContactPolicyTest {
    @Test fun trimsAndCollapsesContactNameWhitespace() {
        val result = EmergencyContactPolicy.validate("  Alex   Doe  ", "+91 98765 43210", emptyList())
        assertEquals("Alex Doe", result.name)
        assertNull(result.error)
    }

    @Test fun normalizesPhoneSeparatorsAndPreservesLeadingPlus() {
        val result = EmergencyContactPolicy.validate("Alex", "+91 (98765)-43210", emptyList())
        assertEquals("+919876543210", result.phone)
        assertNull(result.error)
    }

    @Test fun acceptsPhoneWithoutCountryCodePrefix() {
        val result = EmergencyContactPolicy.validate("Alex", "9876543210", emptyList())
        assertEquals("9876543210", result.phone)
        assertNull(result.error)
    }

    @Test fun removesControlAndBidiFormattingCharactersFromNames() {
        val result = EmergencyContactPolicy.validate("Alex\u202EDoe\n", "9876543210", emptyList())
        assertEquals("Alex Doe", result.name)
        assertNull(result.error)
    }

    @Test fun rejectsBlankName() {
        assertEquals("Enter a contact name.", EmergencyContactPolicy.validate("  ", "9876543210", emptyList()).error)
    }

    @Test fun rejectsNameLongerThanSixtyCharacters() {
        assertEquals("Contact name must be 60 characters or fewer.", EmergencyContactPolicy.validate("a".repeat(61), "9876543210", emptyList()).error)
    }

    @Test fun acceptsNameAtSixtyCharacterBoundary() {
        assertNull(EmergencyContactPolicy.validate("a".repeat(60), "9876543210", emptyList()).error)
    }

    @Test fun rejectsTooFewOrTooManyDigits() {
        assertEquals(true, EmergencyContactPolicy.validate("Alex", "123456", emptyList()).error != null)
        assertEquals(true, EmergencyContactPolicy.validate("Alex", "1".repeat(16), emptyList()).error != null)
    }

    @Test fun rejectsInvalidCharactersAndMisplacedPlus() {
        assertEquals(true, EmergencyContactPolicy.validate("Alex", "98765abc10", emptyList()).error != null)
        assertEquals(true, EmergencyContactPolicy.validate("Alex", "91+9876543210", emptyList()).error != null)
    }

    @Test fun rejectsDuplicateRegardlessOfFormatting() {
        val result = EmergencyContactPolicy.validate("Alex", "+91 98765-43210", listOf("+919876543210"))
        assertEquals("This phone number is already saved.", result.error)
    }

    @Test fun doesNotTreatDifferentCountryCodesAsDuplicate() {
        assertNull(EmergencyContactPolicy.validate("Alex", "+1 9876543210", listOf("+919876543210")).error)
    }

    @Test fun rejectsNonAsciiNumeralsInsteadOfPersistingUnexpectedDigits() {
        assertEquals(true, EmergencyContactPolicy.validate("Alex", "１２３４５６７８９０", emptyList()).error != null)
    }


    @Test fun normalizesLegacyContactsAndKeepsOnlyFirstPrimary() {
        val contacts = listOf(
            EmergencyContact("550e8400-e29b-41d4-a716-446655440001", "  Alex   Doe ", "+91 98765 43210", true),
            EmergencyContact("550e8400-e29b-41d4-a716-446655440002", "Sam", "9876543210", true)
        )
        val safe = EmergencyContactPolicy.normalizeStoredContacts(contacts)
        assertEquals(2, safe.size)
        assertEquals("Alex Doe", safe[0].name)
        assertEquals("+919876543210", safe[0].phone)
        assertEquals("9876543210", safe[1].phone)
        assertEquals(true, safe[0].primary)
        assertEquals(false, safe[1].primary)
    }

    @Test fun malformedLegacyContactsAreSkippedWithoutDroppingValidOnes() {
        val contacts = listOf(
            EmergencyContact("bad-id", "Invalid", "9876543210", true),
            EmergencyContact("550e8400-e29b-41d4-a716-446655440003", "Valid", "+91 98765 43210", true),
            EmergencyContact("550e8400-e29b-41d4-a716-446655440004", "Duplicate", "+91 (98765)-43210", false),
            EmergencyContact("550e8400-e29b-41d4-a716-446655440005", "Invalid phone", "123", false)
        )
        val safe = EmergencyContactPolicy.normalizeStoredContacts(contacts)
        assertEquals(1, safe.size)
        assertEquals("Valid", safe.single().name)
    }

    @Test fun legacyNormalizationBoundsCandidateCount() {
        val invalid = (1..100).map { index ->
            EmergencyContact("bad-$index", "Invalid", "9876543210", false)
        }
        val validAfterLimit = EmergencyContact(
            "550e8400-e29b-41d4-a716-446655440007", "Beyond limit", "9876543211", true
        )
        assertTrue(EmergencyContactPolicy.normalizeStoredContacts(invalid + validAfterLimit).isEmpty())
    }

    @Test fun duplicateStoredIdsAreSkipped() {
        val sameId = "550e8400-e29b-41d4-a716-446655440006"
        val safe = EmergencyContactPolicy.normalizeStoredContacts(
            listOf(
                EmergencyContact(sameId, "First", "9876543210", true),
                EmergencyContact(sameId.uppercase(), "Second", "9876543211", false)
            )
        )
        assertEquals(1, safe.size)
        assertEquals("First", safe.single().name)
    }

    @Test fun storedContactListIsBoundedToFiveValidEntries() {
        val contacts = (1..7).map { index ->
            EmergencyContact(
                "550e8400-e29b-41d4-a716-${index.toString().padStart(12, '0')}",
                "Contact $index",
                "98765${index.toString().padStart(5, '0')}",
                index == 1
            )
        }
        assertEquals(5, EmergencyContactPolicy.normalizeStoredContacts(contacts).size)
    }

    @Test fun requiresAtLeastOneContactAndExactlyOnePrimary() {
        assertEquals(true, EmergencyContactPolicy.hasExactlyOnePrimary(1, 1))
        assertEquals(true, EmergencyContactPolicy.hasExactlyOnePrimary(5, 1))
        assertEquals(false, EmergencyContactPolicy.hasExactlyOnePrimary(0, 0))
        assertEquals(false, EmergencyContactPolicy.hasExactlyOnePrimary(2, 0))
        assertEquals(false, EmergencyContactPolicy.hasExactlyOnePrimary(2, 2))
    }

    @Test fun rejectsContactCountsAboveConfiguredMaximum() {
        assertEquals(false, EmergencyContactPolicy.hasExactlyOnePrimary(6, 1))
    }

    @Test fun rejectsNegativeContactCounts() {
        assertEquals(false, EmergencyContactPolicy.hasExactlyOnePrimary(-1, 1))
        assertEquals(false, EmergencyContactPolicy.hasExactlyOnePrimary(1, -1))
    }
}

class EmergencyContactPolicyAdditionalTests {

    @Test fun contactNameLengthCountsUnicodeCodePointsRatherThanUtf16Units() {
        assertNull(EmergencyContactPolicy.validate("😀".repeat(60), "9876543210", emptyList()).error)
        assertEquals(
            "Contact name must be 60 characters or fewer.",
            EmergencyContactPolicy.validate("😀".repeat(61), "9876543210", emptyList()).error
        )
    }

    @Test fun removesSupplementaryUnicodeFormatControlsFromContactNames() {
        val supplementaryFormat = String(Character.toChars(0xE0001))
        val result = EmergencyContactPolicy.validate(
            "Alex${supplementaryFormat}Doe", "9876543210", emptyList()
        )
        assertEquals("Alex Doe", result.name)
        assertNull(result.error)
    }
    @Test fun acceptsMinimumAndMaximumAsciiPhoneDigitCounts() {
        assertNull(EmergencyContactPolicy.validate("Alex", "1234567", emptyList()).error)
        assertNull(EmergencyContactPolicy.validate("Alex", "+123456789012345", emptyList()).error)
    }

    @Test fun storedContactLimitKeepsAtMostFiveValidContacts() {
        val contacts = (1..8).map { index ->
            EmergencyContact(
                "550e8400-e29b-41d4-a716-" + index.toString().padStart(12, '0'),
                "Contact $index", "+91987654" + index.toString().padStart(4, '0'), index == 1
            )
        }
        assertEquals(5, EmergencyContactPolicy.normalizeStoredContacts(contacts).size)
    }

    @Test fun contactNameSanitizationPreservesEmojiJoinerSequences() {
        val family = "👨‍👩‍👧‍👦"
        assertEquals(family, EmergencyContactPolicy.validate(family, "9876543210", emptyList()).name)
    }

    @Test fun legacyContactMigrationScansAtMostOneHundredCandidates() {
        val invalid = (1..100).map { index -> EmergencyContact("invalid-$index", "Invalid", "9876543210", true) }
        val valid = EmergencyContact("550e8400-e29b-41d4-a716-446655440001", "Valid", "9876543211", true)
        assertEquals(emptyList<EmergencyContact>(), EmergencyContactPolicy.normalizeStoredContacts(invalid + valid))
    }

}
