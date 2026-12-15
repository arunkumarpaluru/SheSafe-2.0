package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCompanionLanguagePolicyTest {
    @Test fun exposesUniqueValidLanguageTags() {
        val tags = VoiceCompanionLanguagePolicy.languages.map { it.tag }
        assertEquals(23, tags.size)
        assertEquals(tags.size, tags.toSet().size)
        tags.forEach { assertTrue("Invalid locale tag: $it", VoiceCompanionLanguagePolicy.isValidLanguageTag(it)) }
    }

    @Test fun resolvesMissingOrUnsupportedSavedLanguageToEnglish() {
        assertEquals("en-IN", VoiceCompanionLanguagePolicy.resolveSelection(null))
        assertEquals("en-IN", VoiceCompanionLanguagePolicy.resolveSelection("xx-XX"))
        assertEquals("te-IN", VoiceCompanionLanguagePolicy.resolveSelection("te-IN"))
    }

    @Test fun rejectsCaseMismatchedAndWhitespacePaddedLocaleTags() {
        assertFalse(VoiceCompanionLanguagePolicy.isValidLanguageTag("TE-in"))
        assertFalse(VoiceCompanionLanguagePolicy.isValidLanguageTag(" te-IN "))
    }

    @Test fun rejectsLocaleTagsOutsideThePublishedLanguageList() {
        assertFalse(VoiceCompanionLanguagePolicy.isValidLanguageTag("xx-XX"))
        assertFalse(VoiceCompanionLanguagePolicy.isValidLanguageTag(""))
    }
}
