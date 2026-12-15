package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OfflineEmergencyResourcePolicyTest {
    private fun validate(
        name: String = "City Hospital",
        category: String = "Hospital",
        address: String = "Main Road",
        phone: String = "+919876543210",
        latitude: String = "",
        longitude: String = "",
        count: Int = 0
    ) = OfflineEmergencyResourcePolicy.validationError(
        name, category, address, phone, latitude, longitude, count
    )

    @Test fun acceptsValidResourceWithoutCoordinates() {
        assertNull(validate())
    }

    @Test fun acceptsValidResourceWithCoordinatePair() {
        assertNull(validate(latitude = "15.8281", longitude = "78.0373"))
    }

    @Test fun requiresNameCategoryAndAddress() {
        assertEquals("Enter a service name, category and address.", validate(name = " "))
        assertEquals("Enter a service name, category and address.", validate(category = ""))
        assertEquals("Enter a service name, category and address.", validate(address = ""))
    }

    @Test fun rejectsUnsupportedPhoneCharacters() {
        assertEquals("Check the phone number format.", validate(phone = "+91ABC123"))
    }

    @Test fun rejectsNonAsciiNumeralsInPhoneNumbers() {
        assertEquals("Check the phone number format.", validate(phone = "+９１９８７６５４３２１０"))
        assertNull(validate(phone = "+919876543210"))
    }

    @Test fun acceptsSupportedPhoneFormattingCharacters() {
        assertNull(validate(phone = "+91 (987) 654-3210"))
        assertNull(validate(phone = "9876543210"))
    }

    @Test fun coordinatesMustBeProvidedAsAValidPair() {
        val expected = "Enter valid latitude and longitude together, or leave both blank."
        assertEquals(expected, validate(latitude = "15.8"))
        assertEquals(expected, validate(latitude = "91", longitude = "78"))
        assertEquals(expected, validate(latitude = "15", longitude = "-181"))
        assertEquals(expected, validate(latitude = "NaN", longitude = "78"))
        assertEquals(expected, validate(latitude = "15", longitude = "Infinity"))
    }

    @Test fun rejectsNegativeResourceCount() {
        assertEquals(
            "The offline resource count is invalid. Reload the list and try again.",
            validate(count = -1)
        )
    }

    @Test fun enforcesMaximumResourceCount() {
        val expected = "The offline list is full (100 entries). Delete an entry before adding another."
        assertEquals(expected, validate(count = 100))
        assertEquals(expected, validate(count = 101))
        assertNull(validate(count = 99))
    }
}

    @Test fun rejectsPhoneNumbersWithoutSevenToFifteenDigits() {
        val expected = "Enter 7–15 phone digits with optional +, spaces, hyphens or parentheses."
        assertEquals(expected, validate(phone = "+++++"))
        assertEquals(expected, validate(phone = "123456"))
        assertEquals(expected, validate(phone = "1".repeat(16)))
        assertNull(validate(phone = ""))
    }

    @Test fun rejectsControlCharactersAndBidiOverridesInServiceDetails() {
        val expected = "Remove unsupported control characters from the service details."
        assertEquals(expected, validate(name = "City\\u0000Hospital"))
        assertEquals(expected, validate(category = "Hosp\\u202Eital"))
        assertEquals(expected, validate(address = "Main\\u2066Road\\u2069"))
    }

    @Test fun enforcesFieldLengthBoundaries() {
        val expected = "Service name, category or address exceeds its allowed length."
        assertNull(validate(name = "N".repeat(OfflineEmergencyResourcePolicy.MAX_NAME_LENGTH)))
        assertEquals(expected, validate(name = "N".repeat(OfflineEmergencyResourcePolicy.MAX_NAME_LENGTH + 1)))
        assertEquals(expected, validate(category = "C".repeat(OfflineEmergencyResourcePolicy.MAX_CATEGORY_LENGTH + 1)))
        assertEquals(expected, validate(address = "A".repeat(OfflineEmergencyResourcePolicy.MAX_ADDRESS_LENGTH + 1)))
    }

    @Test fun rejectsOverlongPhoneField() {
        assertEquals(
            "Enter 7–15 phone digits with optional +, spaces, hyphens or parentheses.",
            validate(phone = "+1 " + "2".repeat(22))
        )
    
    @Test fun rejectsPhoneNumbersWithoutSevenToFifteenDigits() {
        val expected = "Enter 7–15 phone digits with optional +, spaces, hyphens or parentheses."
        assertEquals(expected, validate(phone = "+++++"))
        assertEquals(expected, validate(phone = "123456"))
        assertEquals(expected, validate(phone = "1".repeat(16)))
        assertNull(validate(phone = ""))
    }

    @Test fun rejectsControlCharactersAndBidiOverridesInServiceDetails() {
        val expected = "Remove unsupported control characters from the service details."
        assertEquals(expected, validate(name = "City\u0000Hospital"))
        assertEquals(expected, validate(category = "Hosp\u202Eital"))
        assertEquals(expected, validate(address = "Main\u2066Road\u2069"))
    }

    @Test fun enforcesFieldLengthBoundaries() {
        val expected = "Service name, category or address exceeds its allowed length."
        assertNull(validate(name = "N".repeat(OfflineEmergencyResourcePolicy.MAX_NAME_LENGTH)))
        assertEquals(expected, validate(name = "N".repeat(OfflineEmergencyResourcePolicy.MAX_NAME_LENGTH + 1)))
        assertEquals(expected, validate(category = "C".repeat(OfflineEmergencyResourcePolicy.MAX_CATEGORY_LENGTH + 1)))
        assertEquals(expected, validate(address = "A".repeat(OfflineEmergencyResourcePolicy.MAX_ADDRESS_LENGTH + 1)))
    }

    @Test fun rejectsOverlongPhoneField() {
        assertEquals(
            "Enter 7–15 phone digits with optional +, spaces, hyphens or parentheses.",
            validate(phone = "+1 " + "2".repeat(22))
        )
    }
}
