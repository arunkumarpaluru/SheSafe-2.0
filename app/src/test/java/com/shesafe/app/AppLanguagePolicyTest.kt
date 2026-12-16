package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLanguagePolicyTest {
    @Test fun everySupportedLanguageHasUniqueTagAndNonBlankLabel() {
        val languages = AppLanguagePolicy.languages
        assertTrue(languages.isNotEmpty())
        assertEquals(languages.size, languages.map { it.tag }.toSet().size)
        assertTrue(languages.all { it.label.isNotBlank() && it.resourceLocale.isNotBlank() })
    }

    @Test fun speechAndUiLanguageCatalogsStayAligned() {
        assertEquals(
            AppLanguagePolicy.languages.map { it.tag }.toSet(),
            VoiceCompanionLanguagePolicy.languages.map { it.tag }.toSet()
        )
    }

    @Test fun localizedCatalogContainsOnlyBundledUiAndSosResources() {
        assertEquals(
            listOf("en-IN", "hi-IN", "te-IN"),
            AppLanguagePolicy.localizedLanguages.map { it.tag }
        )
    }

    @Test fun unsupportedUiLocalesFallBackToSystemWhileRemainingAvailableForSpeech() {
        assertEquals(AppLanguagePolicy.SYSTEM, AppLanguagePolicy.resolveLocalized("kn-IN"))
        assertEquals(AppLanguagePolicy.SYSTEM, AppLanguagePolicy.resolveLocalized("as-IN"))
        assertEquals("kn-IN", AppLanguagePolicy.resolve("kn-IN"))
    }

    @Test fun knownTagsResolveExactly() {
        AppLanguagePolicy.languages.forEach { language ->
            assertEquals(language.tag, AppLanguagePolicy.resolve(language.tag))
        }
    }

    @Test fun unknownAndMissingTagsFallBackToSystem() {
        assertEquals(AppLanguagePolicy.SYSTEM, AppLanguagePolicy.resolve(null))
        assertEquals(AppLanguagePolicy.SYSTEM, AppLanguagePolicy.resolve("xx-INVALID"))
    }

    @Test fun systemSelectionRestoresCurrentDeviceLocale() {
        assertEquals("te-IN", AppLanguagePolicy.effectiveTag(AppLanguagePolicy.SYSTEM, "te-IN"))
        assertEquals("te-IN", AppLanguagePolicy.effectiveTag("invalid", "te-IN"))
    }

    @Test fun explicitLanguageOverridesDeviceLocale() {
        assertEquals("hi-IN", AppLanguagePolicy.effectiveTag("hi-IN", "te-IN"))
    }
}
