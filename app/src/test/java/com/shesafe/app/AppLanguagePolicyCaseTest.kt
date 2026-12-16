package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLanguagePolicyCaseTest {
    @Test fun resolvesSupportedTagsWithoutCaseSensitivity() {
        assertEquals("te-IN", AppLanguagePolicy.resolve("te-in"))
        assertEquals("te-IN", AppLanguagePolicy.resolve("TE-IN"))
        assertEquals("hi-IN", AppLanguagePolicy.resolve("HI-in"))
        assertEquals("en-IN", AppLanguagePolicy.resolve("en-in"))
    }

    @Test fun resolvesSystemSentinelWithoutCaseSensitivity() {
        assertEquals(AppLanguagePolicy.SYSTEM, AppLanguagePolicy.resolve("SYSTEM"))
    }

    @Test fun unsupportedTagsFallBackToSystem() {
        assertEquals(AppLanguagePolicy.SYSTEM, AppLanguagePolicy.resolve("ta-IN"))
        assertEquals(AppLanguagePolicy.SYSTEM, AppLanguagePolicy.resolve("xx-XX"))
        assertEquals(AppLanguagePolicy.SYSTEM, AppLanguagePolicy.resolve(null))
    }

    @Test fun onlyEnglishHindiAndTeluguAreSelectable() {
        assertEquals(listOf("en-IN", "hi-IN", "te-IN"), AppLanguagePolicy.languages.map { it.tag })
        assertEquals(listOf("en", "hi", "te"), AppLanguagePolicy.languages.map { it.resourceLocale })
        val tags = AppLanguagePolicy.languages.map { it.tag }
        assertEquals(tags.size, tags.toSet().size)
        assertTrue(tags.contains("te-IN"))
    }
}
