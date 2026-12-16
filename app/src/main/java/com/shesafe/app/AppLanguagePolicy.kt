package com.shesafe.app

/** Supported app and SOS languages: English, Hindi, and Telugu. */
data class AppLanguage(val label: String, val tag: String, val resourceLocale: String)

object AppLanguagePolicy {
    val languages = listOf(
        AppLanguage("English", "en-IN", "en"),
        AppLanguage("हिन्दी", "hi-IN", "hi"),
        AppLanguage("తెలుగు", "te-IN", "te")
    )
    const val SYSTEM = "system"

    fun resolve(tag: String?): String = when {
        tag.equals(SYSTEM, ignoreCase = true) -> SYSTEM
        else -> languages.firstOrNull { it.tag.equals(tag, ignoreCase = true) }?.tag ?: SYSTEM
    }
}
