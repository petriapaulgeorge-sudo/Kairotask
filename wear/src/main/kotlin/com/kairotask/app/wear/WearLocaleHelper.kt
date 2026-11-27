package com.kairotask.app.wear

import android.content.Context
import android.content.res.Configuration
import com.kairotask.app.core.model.SupportedLanguage
import java.util.Locale

/**
 * Returns a localized [Context] configured with the active [SupportedLanguage] synced from the
 * paired phone over Bluetooth, including automatic RTL layout direction for Arabic (`ar`).
 */
internal fun Context.localizedForWear(languageTag: String): Context {
    val supported = SupportedLanguage.fromTagOrNull(languageTag) ?: SupportedLanguage.ENGLISH
    val javaTag = if (supported.tag == "in") "id" else supported.tag
    val locale = Locale.forLanguageTag(javaTag)
    val config = Configuration(resources.configuration)
    config.setLocale(locale)
    config.setLayoutDirection(locale)
    return createConfigurationContext(config)
}
