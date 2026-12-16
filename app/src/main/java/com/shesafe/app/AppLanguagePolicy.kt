package com.shesafe.app

/** The 22 languages listed in the Eighth Schedule of the Constitution of India, plus English. */
data class AppLanguage(val label: String, val tag: String, val resourceLocale: String)

object AppLanguagePolicy {
    val languages = listOf(
        AppLanguage("English", "en-IN", "en"),
        AppLanguage("অসমীয়া", "as-IN", "as"),
        AppLanguage("বাংলা", "bn-IN", "bn"),
        AppLanguage("बड़ो", "brx-IN", "brx"),
        AppLanguage("डोगरी", "doi-IN", "doi"),
        AppLanguage("ગુજરાતી", "gu-IN", "gu"),
        AppLanguage("हिन्दी", "hi-IN", "hi"),
        AppLanguage("ಕನ್ನಡ", "kn-IN", "kn"),
        AppLanguage("کٲشُر", "ks-IN", "ks"),
        AppLanguage("कोंकणी", "kok-IN", "kok"),
        AppLanguage("मैथिली", "mai-IN", "mai"),
        AppLanguage("മലയാളം", "ml-IN", "ml"),
        AppLanguage("মেইতেইলোন", "mni-IN", "mni"),
        AppLanguage("मराठी", "mr-IN", "mr"),
        AppLanguage("नेपाली", "ne-IN", "ne"),
        AppLanguage("ଓଡ଼ିଆ", "or-IN", "or"),
        AppLanguage("ਪੰਜਾਬੀ", "pa-IN", "pa"),
        AppLanguage("संस्कृतम्", "sa-IN", "sa"),
        AppLanguage("ᱥᱟᱱᱛᱟᱲᱤ", "sat-IN", "sat"),
        AppLanguage("سنڌي", "sd-IN", "sd"),
        AppLanguage("தமிழ்", "ta-IN", "ta"),
        AppLanguage("తెలుగు", "te-IN", "te"),
        AppLanguage("اردو", "ur-IN", "ur")
    )
    // Only locales with bundled Android string and SOS-message resources are offered
    // as UI/message translations. The full catalog remains available to speech features.
    val localizedLanguages = languages.filter { it.tag in setOf("en-IN", "hi-IN", "te-IN") }

    const val SYSTEM = "system"
    fun resolve(tag: String?): String = if (tag == SYSTEM) SYSTEM else languages.firstOrNull { it.tag == tag }?.tag ?: SYSTEM

    fun resolveLocalized(tag: String?): String =
        if (tag == SYSTEM) SYSTEM else localizedLanguages.firstOrNull { it.tag == tag }?.tag ?: SYSTEM

    fun effectiveTag(selectedTag: String?, systemTag: String): String {
        val selected = resolve(selectedTag)
        return if (selected == SYSTEM) systemTag else selected
    }
}
