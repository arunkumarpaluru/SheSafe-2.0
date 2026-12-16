package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Test

class MedicalIdPolicyTest {
    @Test fun trimsWhitespaceAndBoundsEveryField() {
        val normalized = MedicalIdPolicy.normalize(MedicalProfile(
            bloodGroup = "  O+  ",
            allergies = "a".repeat(600),
            conditions = "c".repeat(600),
            medications = "m".repeat(600),
            emergencyNote = "n".repeat(600)
        ))
        assertEquals("O+", normalized.bloodGroup)
        assertEquals(500, normalized.allergies.length)
        assertEquals(500, normalized.conditions.length)
        assertEquals(500, normalized.medications.length)
        assertEquals(500, normalized.emergencyNote.length)
    }
    @Test fun blankProfileRemainsBlank() {
        assertEquals(MedicalProfile(), MedicalIdPolicy.normalize(MedicalProfile()))
    }
}
