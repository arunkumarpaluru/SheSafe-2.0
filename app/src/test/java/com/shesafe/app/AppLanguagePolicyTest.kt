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

    @Test fun localizedCatalogContainsOnlyBundledUiAndSosResources() {
        assertEquals(
            listOf("en-IN", "hi-IN", "te-IN"),
            AppLanguagePolicy.localizedLanguages.map { it.tag }
        )
    }

    @Test fun unsupportedLocalesFallBackToSystem() {
        assertEquals(AppLanguagePolicy.SYSTEM, AppLanguagePolicy.resolveLocalized("kn-IN"))
        assertEquals(AppLanguagePolicy.SYSTEM, AppLanguagePolicy.resolve("as-IN"))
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

class AppLanguagePolicyAdditionalTests {

    @Test fun knownLanguageTagsResolveRegardlessOfBcp47LetterCase() {
        assertEquals("en-IN", AppLanguagePolicy.resolve("EN-in"))
        assertEquals("hi-IN", AppLanguagePolicy.resolve("HI-in"))
        assertEquals("te-IN", AppLanguagePolicy.resolve("te-in"))
    }
    @Test fun localizedLanguageResolutionUsesCaseInsensitiveTags() {
        assertEquals("en-IN", AppLanguagePolicy.resolveLocalized("EN-in"))
        assertEquals("te-IN", AppLanguagePolicy.resolveLocalized("TE-in"))
    }

}
