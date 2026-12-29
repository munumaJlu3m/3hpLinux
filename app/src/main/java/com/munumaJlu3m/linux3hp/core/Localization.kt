package com.munumaJlu3m.linux3hp.core

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import java.util.Locale

fun AppLanguage.toJavaLocale(): Locale = when (this) {
    AppLanguage.EN -> Locale.ENGLISH
    AppLanguage.RU -> Locale("ru")
    AppLanguage.ES -> Locale("es")
    AppLanguage.ZH -> Locale.SIMPLIFIED_CHINESE
    AppLanguage.DE -> Locale("de")
}

fun Context.withAppLanguage(language: AppLanguage): Context {
    val locale = language.toJavaLocale()
    Locale.setDefault(locale)
    val config = Configuration(resources.configuration)
    config.setLocale(locale)
    config.setLocales(LocaleList(locale))
    config.setLayoutDirection(locale)
    return createConfigurationContext(config)
}
