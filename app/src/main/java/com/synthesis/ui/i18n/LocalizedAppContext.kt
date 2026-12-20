package com.synthesis.ui.i18n

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** Resolve Android resources with the user's current app language without mutating global locale. */
fun localizedAppContext(context: Context): Context {
    val locale = Locale.forLanguageTag(AppLanguageManager.readEffectiveLanguage(context).code)
    val existing = context.resources.configuration
    if (!existing.locales.isEmpty && existing.locales[0] == locale) return context
    val configuration = Configuration(existing).apply {
        setLocale(locale)
        setLayoutDirection(locale)
    }
    return context.createConfigurationContext(configuration)
}
