package com.shesafe.app

/** Locales currently bundled for the app interface and SOS message resources. */
data class AppLanguage(val label: String, val tag: String, val resourceLocale: String)

object AppLanguagePolicy {
    val languages = listOf(
        AppLanguage("English", "en-IN", "en"),
        AppLanguage("हिन्दी", "hi-IN", "hi"),
        AppLanguage("తెలుగు", "te-IN", "te")
    )
    val localizedLanguages = languages

    const val SYSTEM = "system"

    fun resolve(tag: String?): String =
        if (tag == SYSTEM) SYSTEM else languages.firstOrNull { it.tag.equals(tag, ignoreCase = true) }?.tag ?: SYSTEM

    fun resolveLocalized(tag: String?): String = resolve(tag)

    fun effectiveTag(selectedTag: String?, systemTag: String): String {
        val selected = resolve(selectedTag)
        return if (selected == SYSTEM) systemTag else selected
    }
}
