package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLanguagePolicyTest {
    @Test fun resolvesSupportedTagsCaseInsensitively() {
        assertEquals("te-IN", AppLanguagePolicy.resolve("TE-in"))
        assertEquals("hi-IN", AppLanguagePolicy.resolve("hi-in"))
    }

    @Test fun acceptsUnderscoreLocaleSeparatorsFromLegacySettings() {
        assertEquals("ta-IN", AppLanguagePolicy.resolve("ta_IN"))
    }

    @Test fun invalidAndMissingTagsFallBackToSystem() {
        assertEquals(AppLanguagePolicy.SYSTEM, AppLanguagePolicy.resolve(null))
        assertEquals(AppLanguagePolicy.SYSTEM, AppLanguagePolicy.resolve(""))
        assertEquals(AppLanguagePolicy.SYSTEM, AppLanguagePolicy.resolve("xx-XX"))
        assertEquals(AppLanguagePolicy.SYSTEM, AppLanguagePolicy.resolve("en"))
    }

    @Test fun systemSelectionIsCaseInsensitive() {
        assertEquals(AppLanguagePolicy.SYSTEM, AppLanguagePolicy.resolve("SYSTEM"))
    }
}
