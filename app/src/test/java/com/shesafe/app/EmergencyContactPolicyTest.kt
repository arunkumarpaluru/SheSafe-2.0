package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test fun rejectsBlankName() {
        assertEquals("Enter a contact name.", EmergencyContactPolicy.validate("  ", "9876543210", emptyList()).error)
    }

    @Test fun rejectsNameLongerThanSixtyCharacters() {
        assertEquals("Contact name must be 60 characters or fewer.", EmergencyContactPolicy.validate("a".repeat(61), "9876543210", emptyList()).error)
    }

    @Test fun acceptsNameAtSixtyCharacterBoundary() {
        assertNull(EmergencyContactPolicy.validate("a".repeat(60), "9876543210", emptyList()).error)
    }

    @Test fun rejectsBidirectionalOverrideAndIsolationControlsInContactNames() {
        assertEquals(
            "Contact name contains unsupported control characters.",
            EmergencyContactPolicy.validate("Alex\u202E", "9876543210", emptyList()).error
        )
        assertEquals(
            "Contact name contains unsupported control characters.",
            EmergencyContactPolicy.validate("\u2066Alex\u2069", "9876543210", emptyList()).error
        )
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

    @Test fun rejectsAsciiAndUnicodeControlCharactersInContactNames() {
        listOf("\u0000", "\u007F", "\u0085").forEach { control ->
            assertEquals(
                "Contact name contains unsupported control characters.",
                EmergencyContactPolicy.validate("Alex${control}Doe", "9876543210", emptyList()).error
            )
        }
    }
    @Test fun acceptsPhoneAtSevenDigitMinimum() {
        assertNull(EmergencyContactPolicy.validate("Alex", "1234567", emptyList()).error)
    }

    @Test fun acceptsPhoneAtFifteenDigitMaximum() {
        assertNull(EmergencyContactPolicy.validate("Alex", "1".repeat(15), emptyList()).error)
    }

    @Test fun rejectsPhoneAtSixteenDigitBoundary() {
        assertEquals(true, EmergencyContactPolicy.validate("Alex", "1".repeat(16), emptyList()).error != null)
    }

}
