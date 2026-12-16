package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineEmergencyResourcePolicyTest {
    @Test fun removesControlAndBidirectionalFormattingCharacters() {
        assertEquals(
            "City Hospital Main Road",
            OfflineEmergencyResourcePolicy.sanitizeText("City\u0000 Hospital\u202E Main Road\u200E\u200F\u061C", 80)
        )
    }

    @Test fun trimsCollapsesWhitespaceAndAppliesFieldLimit() {
        assertEquals("Emergency clinic", OfflineEmergencyResourcePolicy.sanitizeText("  Emergency   clinic  ", 80))
        assertEquals("Emer", OfflineEmergencyResourcePolicy.sanitizeText("Emergency clinic", 4))
        assertEquals("", OfflineEmergencyResourcePolicy.sanitizeText("Emergency clinic", 0))
        assertEquals("", OfflineEmergencyResourcePolicy.sanitizeText("Emergency clinic", -1))
        assertEquals("City Hospital", OfflineEmergencyResourcePolicy.sanitizeText("City\u0000Hospital", 80))
    }


    @Test fun sanitizerCollapsesUnicodeWhitespace() {
        assertEquals(
            "City Hospital Main Road",
            OfflineEmergencyResourcePolicy.sanitizeText("City\u00A0Hospital\u2003Main Road", 80)
        )
    }

    @Test fun sanitizerCollapsesUnicodeSpaceSeparators() {
        assertEquals(
            "City Hospital Main Road",
            OfflineEmergencyResourcePolicy.sanitizeText("City\u00A0Hospital\u2003Main Road", 80)
        )
    }

    @Test fun sanitizerNeverSplitsSupplementaryUnicodeCharactersAtLimit() {
        assertEquals("A", OfflineEmergencyResourcePolicy.sanitizeText("A😀B", 2))
        assertEquals("A😀", OfflineEmergencyResourcePolicy.sanitizeText("A😀B", 3))
        assertEquals("", OfflineEmergencyResourcePolicy.sanitizeText("😀", 1))
        assertEquals("😀", OfflineEmergencyResourcePolicy.sanitizeText("😀", 2))
    }

    @Test fun coordinateParserAcceptsOnlyFiniteNumericValues() {
        assertEquals(12.5, OfflineEmergencyResourcePolicy.parseFiniteCoordinate(12.5) ?: Double.NaN, 0.0)
        assertEquals(null, OfflineEmergencyResourcePolicy.parseFiniteCoordinate("12.5"))
        assertEquals(null, OfflineEmergencyResourcePolicy.parseFiniteCoordinate(Double.NaN))
        assertEquals(null, OfflineEmergencyResourcePolicy.parseFiniteCoordinate(Double.POSITIVE_INFINITY))
        assertEquals(null, OfflineEmergencyResourcePolicy.parseFiniteCoordinate(null))
    }

    @Test fun timestampParserRequiresExactIntegerNumericValues() {
        assertEquals(123L, OfflineEmergencyResourcePolicy.parseSafeIntegerTimestamp(123L))
        assertEquals(123L, OfflineEmergencyResourcePolicy.parseSafeIntegerTimestamp(123))
        assertEquals(null, OfflineEmergencyResourcePolicy.parseSafeIntegerTimestamp(123.0))
        assertEquals(null, OfflineEmergencyResourcePolicy.parseSafeIntegerTimestamp(123.5))
        assertEquals(null, OfflineEmergencyResourcePolicy.parseSafeIntegerTimestamp("123"))
        assertEquals(null, OfflineEmergencyResourcePolicy.parseSafeIntegerTimestamp(Double.NaN))
        assertEquals(null, OfflineEmergencyResourcePolicy.parseSafeIntegerTimestamp(Long.MAX_VALUE.toString() + "0"))
    }

    @Test fun acceptsPhoneNumbersWithSevenToFifteenDigits() {
        assertTrue(OfflineEmergencyResourcePolicy.isValidPhone("+91 98765 43210"))
        assertTrue(OfflineEmergencyResourcePolicy.isValidPhone("123-4567"))
        assertFalse(OfflineEmergencyResourcePolicy.isValidPhone("123456"))
        assertFalse(OfflineEmergencyResourcePolicy.isValidPhone("1234567890123456"))
    }

    @Test fun rejectsMalformedPhoneNumbers() {
        assertFalse(OfflineEmergencyResourcePolicy.isValidPhone("++919876543210"))
        assertFalse(OfflineEmergencyResourcePolicy.isValidPhone("91+9876543210"))
        assertFalse(OfflineEmergencyResourcePolicy.isValidPhone("call 9876543210"))
        assertFalse(OfflineEmergencyResourcePolicy.isValidPhone("１２３４５６７８９０"))
        assertFalse(OfflineEmergencyResourcePolicy.isValidPhone("١٢٣٤٥٦٧٨٩٠"))
        assertFalse(OfflineEmergencyResourcePolicy.isValidPhone("   "))
    }

    @Test fun acceptsAbsentOrPairedInRangeCoordinates() {
        assertTrue(OfflineEmergencyResourcePolicy.hasValidCoordinates(null, null))
        assertTrue(OfflineEmergencyResourcePolicy.hasValidCoordinates(0.0, 0.0))
        assertTrue(OfflineEmergencyResourcePolicy.hasValidCoordinates(-90.0, 180.0))
    }

    @Test fun rejectsPartialNonFiniteAndOutOfRangeCoordinates() {
        assertFalse(OfflineEmergencyResourcePolicy.hasValidCoordinates(10.0, null))
        assertFalse(OfflineEmergencyResourcePolicy.hasValidCoordinates(null, 10.0))
        assertFalse(OfflineEmergencyResourcePolicy.hasValidCoordinates(Double.NaN, 0.0))
        assertFalse(OfflineEmergencyResourcePolicy.hasValidCoordinates(90.1, 0.0))
        assertFalse(OfflineEmergencyResourcePolicy.hasValidCoordinates(0.0, 180.1))
    }

    @Test fun recordTimestampMustBePositiveAndNotFarInFuture() {
        val now = 1_800_000_000_000L
        assertTrue(OfflineEmergencyResourcePolicy.isValidRecordTimestamp(now, now))
        assertTrue(OfflineEmergencyResourcePolicy.isValidRecordTimestamp(now + 1, now))
        assertFalse(OfflineEmergencyResourcePolicy.isValidRecordTimestamp(0, now))
        assertFalse(OfflineEmergencyResourcePolicy.isValidRecordTimestamp(-1, now))
        assertFalse(OfflineEmergencyResourcePolicy.isValidRecordTimestamp(now + 300_001, now))
        assertFalse(OfflineEmergencyResourcePolicy.isValidRecordTimestamp(now, 0))
    }

    @Test fun entryLimitRejectsNegativeAndFullLists() {
        assertTrue(OfflineEmergencyResourcePolicy.canAddEntry(0))
        assertTrue(OfflineEmergencyResourcePolicy.canAddEntry(99))
        assertFalse(OfflineEmergencyResourcePolicy.canAddEntry(100))
        assertFalse(OfflineEmergencyResourcePolicy.canAddEntry(-1))
    }
}
