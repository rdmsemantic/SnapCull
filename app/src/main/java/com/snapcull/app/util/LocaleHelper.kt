package com.snapcull.app.util

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import java.util.Locale

/**
 * Recursos localizados fuera de Compose (p. ej. títulos de mazos en DeckAggregator).
 * Si [tag] está vacío se usan los recursos base (idioma del sistema).
 */
fun localizedResources(context: Context, tag: String): Resources {
    if (tag.isBlank()) return context.resources
    val locale = Locale.forLanguageTag(tag)
    val base = context.resources.configuration
    val config = Configuration(base)
    config.setLocale(locale)
    return context.createConfigurationContext(config).resources
}

/** Locale efectivo de unos recursos (para fechas/meses). */
fun Resources.effectiveLocale(): Locale = configuration.locales[0]
