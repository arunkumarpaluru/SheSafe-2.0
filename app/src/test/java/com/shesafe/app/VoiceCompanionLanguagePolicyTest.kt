package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCompanionLanguagePolicyTest {
    @Test fun exposesUniqueValidLanguageTags() {
        val tags = VoiceCompanionLanguagePolicy.languages.map { it.tag }
        assertEquals(3, tags.size)
        assertEquals(tags.size, tags.toSet().size)
        tags.forEach { assertTrue("Invalid locale tag: $it", VoiceCompanionLanguagePolicy.isValidLanguageTag(it)) }
    }

    @Test fun resolvesMissingOrUnsupportedSavedLanguageToEnglish() {
        assertEquals("en-IN", VoiceCompanionLanguagePolicy.resolveSelection(null))
        assertEquals("en-IN", VoiceCompanionLanguagePolicy.resolveSelection("xx-XX"))
        assertEquals("te-IN", VoiceCompanionLanguagePolicy.resolveSelection("te-IN"))
        assertEquals("te-IN", VoiceCompanionLanguagePolicy.resolveSelection("te-in"))
        assertEquals("te-IN", VoiceCompanionLanguagePolicy.resolveSelection("TE-IN"))
    }

    @Test fun acceptsSupportedLocaleTagsWithoutCaseSensitivity() {
        assertTrue(VoiceCompanionLanguagePolicy.isValidLanguageTag("TE-in"))
    }

    @Test fun rejectsLocaleTagsOutsideThePublishedLanguageList() {
        assertFalse(VoiceCompanionLanguagePolicy.isValidLanguageTag("xx-XX"))
        assertFalse(VoiceCompanionLanguagePolicy.isValidLanguageTag("ur-IN"))
        assertFalse(VoiceCompanionLanguagePolicy.isValidLanguageTag("ta-IN"))
        assertFalse(VoiceCompanionLanguagePolicy.isValidLanguageTag(""))
    }
}
