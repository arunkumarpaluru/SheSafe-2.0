package com.shesafe.app

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

object AppLocaleManager {
    private const val PREFS = "shesafe_locale"
    private const val KEY = "app_language"

    fun selectedLanguage(context: Context): String =
        AppLanguagePolicy.resolve(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, AppLanguagePolicy.SYSTEM))

    fun setLanguage(context: Context, tag: String) {
        val safeTag = AppLanguagePolicy.resolve(tag)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, safeTag).apply()
    }

    fun secondaryLanguage(context: Context): String {
        val stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("secondary_language", "").orEmpty()
        return AppLanguagePolicy.languages.firstOrNull { it.tag == stored }?.tag.orEmpty()
    }

    fun setSecondaryLanguage(context: Context, tag: String) {
        val safeTag = if (tag.isBlank()) "" else AppLanguagePolicy.resolve(tag)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("secondary_language", safeTag).apply()
    }

    fun contextForLanguage(base: Context, tag: String): Context {
        val locale = Locale.forLanguageTag(tag)
        val configuration = Configuration(base.resources.configuration)
        configuration.setLocale(locale)
        configuration.setLayoutDirection(locale)
        return base.createConfigurationContext(configuration)
    }

    fun wrap(base: Context): Context {
        val tag = selectedLanguage(base)
        if (tag == AppLanguagePolicy.SYSTEM) {
            val deviceLocale = base.resources.configuration.locales[0] ?: Locale.getDefault()
            val systemLocale = if (AppLanguagePolicy.languages.any { it.resourceLocale == deviceLocale.language }) {
                deviceLocale
            } else {
                Locale.forLanguageTag("en-IN")
            }
            Locale.setDefault(systemLocale)
            val configuration = Configuration(base.resources.configuration)
            configuration.setLocale(systemLocale)
            configuration.setLayoutDirection(systemLocale)
            return base.createConfigurationContext(configuration)
        }
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val configuration = Configuration(base.resources.configuration)
        configuration.setLocale(locale)
        configuration.setLayoutDirection(locale)
        return base.createConfigurationContext(configuration)
    }
}
