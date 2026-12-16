package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLanguagePolicyTest {
    @Test fun exposesEnglishAndTheTwentyTwoScheduledLanguages() {
        assertEquals(23, AppLanguagePolicy.languages.size)
        assertEquals(23, AppLanguagePolicy.languages.map { it.tag }.toSet().size)
    }

    @Test fun everyLanguageHasNonBlankTagAndResourceLocale() {
        AppLanguagePolicy.languages.forEach { language ->
            assertTrue(language.tag.isNotBlank())
            assertTrue(language.resourceLocale.isNotBlank())
            assertTrue(language.label.isNotBlank())
        }
    }

    @Test fun resolvesOnlySupportedTagsAndTheSystemOption() {
        assertEquals(AppLanguagePolicy.SYSTEM, AppLanguagePolicy.resolve(null))
        assertEquals(AppLanguagePolicy.SYSTEM, AppLanguagePolicy.resolve(""))
        assertEquals(AppLanguagePolicy.SYSTEM, AppLanguagePolicy.resolve("xx-XX"))
        assertEquals(AppLanguagePolicy.SYSTEM, AppLanguagePolicy.resolve(AppLanguagePolicy.SYSTEM))
        assertEquals("te-IN", AppLanguagePolicy.resolve("te-IN"))
    }

    @Test fun resolvesBcp47TagsWithoutCaseSensitivity() {
        assertEquals("te-IN", AppLanguagePolicy.resolve("te-in"))
        assertEquals("te-IN", AppLanguagePolicy.resolve("TE-IN"))
        assertEquals(AppLanguagePolicy.SYSTEM, AppLanguagePolicy.resolve("SYSTEM"))
    }

    @Test fun languageResourceLocalesAreUnique() {
        val locales = AppLanguagePolicy.languages.map { it.resourceLocale }
        assertEquals(locales.size, locales.toSet().size)
        assertFalse(locales.any { it == " " })
    }
}
