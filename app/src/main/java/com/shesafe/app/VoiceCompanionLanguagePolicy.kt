package com.shesafe.app

import java.util.Locale

data class VoiceLanguageOption(val label: String, val tag: String)

/** App-supported speech locale choices; actual model availability is device-dependent. */
object VoiceCompanionLanguagePolicy {
    val languages = listOf(
        VoiceLanguageOption("English", "en-IN"), VoiceLanguageOption("Assamese", "as-IN"),
        VoiceLanguageOption("Bengali", "bn-IN"), VoiceLanguageOption("Bodo", "brx-IN"),
        VoiceLanguageOption("Dogri", "doi-IN"), VoiceLanguageOption("Gujarati", "gu-IN"),
        VoiceLanguageOption("Hindi", "hi-IN"), VoiceLanguageOption("Kannada", "kn-IN"),
        VoiceLanguageOption("Kashmiri", "ks-IN"), VoiceLanguageOption("Konkani", "kok-IN"),
        VoiceLanguageOption("Maithili", "mai-IN"), VoiceLanguageOption("Malayalam", "ml-IN"),
        VoiceLanguageOption("Manipuri (Meitei)", "mni-IN"), VoiceLanguageOption("Marathi", "mr-IN"),
        VoiceLanguageOption("Nepali", "ne-IN"), VoiceLanguageOption("Odia", "or-IN"),
        VoiceLanguageOption("Punjabi", "pa-IN"), VoiceLanguageOption("Sanskrit", "sa-IN"),
        VoiceLanguageOption("Santali", "sat-IN"), VoiceLanguageOption("Sindhi", "sd-IN"),
        VoiceLanguageOption("Tamil", "ta-IN"), VoiceLanguageOption("Telugu", "te-IN"),
        VoiceLanguageOption("Urdu", "ur-IN")
    )

    const val DEFAULT_LANGUAGE = "en-IN"

    fun resolveSelection(storedTag: String?): String =
        languages.firstOrNull { it.tag.equals(storedTag, ignoreCase = true) }?.tag ?: DEFAULT_LANGUAGE

    fun isValidLanguageTag(tag: String): Boolean =
        languages.any { it.tag.equals(tag, ignoreCase = true) } && Locale.forLanguageTag(tag).language.isNotBlank()
}
