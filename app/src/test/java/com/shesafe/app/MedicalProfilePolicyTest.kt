package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Test

class MedicalProfilePolicyTest {
    @Test fun trimsAllMedicalProfileFields() {
        val result = MedicalProfilePolicy.sanitize(
            MedicalProfile(" A+ ", " pollen ", " asthma ", " inhaler ", " call guardian ")
        )
        assertEquals("A+", result.bloodGroup)
        assertEquals("pollen", result.allergies)
        assertEquals("asthma", result.conditions)
        assertEquals("inhaler", result.medications)
        assertEquals("call guardian", result.emergencyNote)
    }

    @Test fun removesNullControlCharactersButPreservesLineBreaks() {
        val result = MedicalProfilePolicy.sanitize(
            MedicalProfile(allergies = " pollen\u0000\nseasonal ")
        )
        assertEquals("pollen\nseasonal", result.allergies)
    }


    @Test fun replacesEmbeddedControlsWithSeparatorsAndPreservesLineBreaks() {
        val result = MedicalProfilePolicy.sanitize(
            MedicalProfile(
                allergies = "pollen\u0000seasonal\nlatex\tfree",
                conditions = "asthma\u0001COPD"
            )
        )
        assertEquals("pollen seasonal\nlatex\tfree", result.allergies)
        assertEquals("asthma COPD", result.conditions)
    }

    @Test fun removesBidiAndInvisibleFormattingControls() {
        val result = MedicalProfilePolicy.sanitize(
            MedicalProfile(
                allergies = "pollen\u202Eseasonal\u200F",
                emergencyNote = "Call\u2066guardian\u2069"
            )
        )
        assertEquals("pollenseasonal", result.allergies)
        assertEquals("Callguardian", result.emergencyNote)
    }

    @Test fun boundsEachMedicalProfileFieldIndependently() {
        val result = MedicalProfilePolicy.sanitize(
            MedicalProfile(
                "A".repeat(30),
                "B".repeat(501),
                "C".repeat(501),
                "D".repeat(501),
                "E".repeat(501)
            )
        )
        assertEquals(24, result.bloodGroup.length)
        assertEquals(500, result.allergies.length)
        assertEquals(500, result.conditions.length)
        assertEquals(500, result.medications.length)
        assertEquals(500, result.emergencyNote.length)
    }
}

class MedicalProfilePolicyAdditionalTests {

    @Test fun sanitizingAnAlreadySanitizedProfileIsIdempotent() {
        val original = MedicalProfile(
            bloodGroup = " A+\u202E ",
            allergies = "pollen\u0000seasonal\nlatex",
            conditions = "asthma\u2066COPD\u2069",
            medications = " inhaler ",
            emergencyNote = "Call\u200Fguardian"
        )
        val once = MedicalProfilePolicy.sanitize(original)
        assertEquals(once, MedicalProfilePolicy.sanitize(once))
    }

    @Test fun fieldLimitsDoNotSplitSupplementaryUnicodeCharacters() {
        val value = "a".repeat(499) + "😀" + "tail"
        val result = MedicalProfilePolicy.sanitize(MedicalProfile(allergies = value)).allergies
        assertEquals(500, result.codePointCount(0, result.length))
        assertEquals(true, result.endsWith("😀"))
    }

    @Test fun removesSupplementaryFormatControlsWhilePreservingEmojiJoiners() {
        val supplementaryFormat = String(Character.toChars(0xE0001))
        val familyEmoji = "👨‍👩‍👧‍👦"
        assertEquals("safe", MedicalProfilePolicy.sanitize(
            MedicalProfile(allergies = "safe$supplementaryFormat")
        ).allergies)
        assertEquals(familyEmoji, MedicalProfilePolicy.sanitize(
            MedicalProfile(allergies = familyEmoji)
        ).allergies)
    }

}
