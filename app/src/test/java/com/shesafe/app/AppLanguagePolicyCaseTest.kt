package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLanguagePolicyCaseTest {
    @Test fun resolvesSupportedTagsWithoutCaseSensitivity() {
        assertEquals("te-IN", AppLanguagePolicy.resolve("te-in"))
        assertEquals("te-IN", AppLanguagePolicy.resolve("TE-IN"))
    }

    @Test fun resolvesSystemSentinelWithoutCaseSensitivity() {
        assertEquals(AppLanguagePolicy.SYSTEM, AppLanguagePolicy.resolve("SYSTEM"))
    }

    @Test fun unsupportedTagsFallBackToSystem() {
        assertEquals(AppLanguagePolicy.SYSTEM, AppLanguagePolicy.resolve("xx-XX"))
        assertEquals(AppLanguagePolicy.SYSTEM, AppLanguagePolicy.resolve(null))
    }

    @Test fun canonicalLanguageTagsRemainUnique() {
        val tags = AppLanguagePolicy.languages.map { it.tag }
        assertEquals(tags.size, tags.toSet().size)
        assertTrue(tags.contains("te-IN"))
    }
}
