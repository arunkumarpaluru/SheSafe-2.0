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

    fun wrap(base: Context): Context {
        val tag = selectedLanguage(base)
        if (tag == AppLanguagePolicy.SYSTEM) return base
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val configuration = Configuration(base.resources.configuration)
        configuration.setLocale(locale)
        configuration.setLayoutDirection(locale)
        return base.createConfigurationContext(configuration)
    }
}
