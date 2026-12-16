package com.shesafe.app

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

object AppLocaleManager {
    private const val PREFS = "shesafe_locale"
    private const val KEY = "app_language"

    fun selectedLanguage(context: Context): String =
        AppLanguagePolicy.resolveLocalized(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, AppLanguagePolicy.SYSTEM))

    fun setLanguage(context: Context, tag: String) {
        val safeTag = AppLanguagePolicy.resolveLocalized(tag)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, safeTag).apply()
    }

    fun secondaryLanguage(context: Context): String {
        val stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("secondary_language", "").orEmpty()
        return AppLanguagePolicy.localizedLanguages.firstOrNull { it.tag == stored }?.tag.orEmpty()
    }

    fun setSecondaryLanguage(context: Context, tag: String) {
        val safeTag = if (tag.isBlank()) "" else AppLanguagePolicy.resolveLocalized(tag)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("secondary_language", safeTag).apply()
    }

    fun contextForLanguage(base: Context, tag: String): Context {
        val safeTag = AppLanguagePolicy.resolve(tag)
        if (safeTag == AppLanguagePolicy.SYSTEM) return base
        val locale = Locale.forLanguageTag(safeTag)
        val configuration = Configuration(base.resources.configuration)
        configuration.setLocale(locale)
        configuration.setLayoutDirection(locale)
        return base.createConfigurationContext(configuration)
    }

    fun wrap(base: Context): Context {
        val selectedTag = selectedLanguage(base)
        val systemLocale = base.resources.configuration.locales.get(0) ?: Locale.getDefault()
        val effectiveTag = AppLanguagePolicy.effectiveTag(selectedTag, systemLocale.toLanguageTag())
        val locale = Locale.forLanguageTag(effectiveTag)
        // Locale.setDefault is process-wide; restore the device locale when the
        // user switches back to System instead of retaining a prior app locale.
        Locale.setDefault(locale)
        if (selectedTag == AppLanguagePolicy.SYSTEM) return base
        val configuration = Configuration(base.resources.configuration)
        configuration.setLocale(locale)
        configuration.setLayoutDirection(locale)
        return base.createConfigurationContext(configuration)
    }
}
