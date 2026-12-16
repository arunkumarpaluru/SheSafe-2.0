package com.shesafe.app

import java.util.Locale

data class VoiceLanguageOption(val label: String, val tag: String)

/** Speech locale choices are intentionally limited to the app's three supported UI languages. */
object VoiceCompanionLanguagePolicy {
    val languages = listOf(
        VoiceLanguageOption("English", "en-IN"),
        VoiceLanguageOption("Hindi", "hi-IN"),
        VoiceLanguageOption("Telugu", "te-IN")
    )

    const val DEFAULT_LANGUAGE = "en-IN"

    fun resolveSelection(storedTag: String?): String =
        languages.firstOrNull { it.tag.equals(storedTag, ignoreCase = true) }?.tag ?: DEFAULT_LANGUAGE

    fun isValidLanguageTag(tag: String): Boolean =
        languages.any { it.tag.equals(tag, ignoreCase = true) } && Locale.forLanguageTag(tag).language.isNotBlank()
}
