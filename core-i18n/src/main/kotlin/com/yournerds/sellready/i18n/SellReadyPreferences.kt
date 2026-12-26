package com.yournerds.sellready.i18n

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

enum class AppLanguage(val tag: String?, val endonym: String?) {
    SYSTEM(null, null),
    ENGLISH("en", "English"),
    SPANISH("es", "Español"),
    FRENCH("fr", "Français"),
    HAITIAN("ht", "Kreyòl ayisyen"),
    PORTUGUESE_BRAZIL("pt-BR", "Português (Brasil)"),
    CHINESE_SIMPLIFIED("zh-Hans-CN", "简体中文"),
    ARABIC("ar", "العربية"),
}

class SellReadyPreferences(context: Context) {
    private val storage = context.getSharedPreferences("sellready-settings", Context.MODE_PRIVATE)

    var currencyCode: String
        get() = storage.getString("default_currency", "USD") ?: "USD"
        set(code) { storage.edit().putString("default_currency", code).apply() }

    var language: AppLanguage
        get() = AppLanguage.entries.firstOrNull { it.tag == storage.getString("app_language", null) }
            ?: AppLanguage.SYSTEM
        set(value) { storage.edit().putString("app_language", value.tag).apply() }

    companion object {
        fun localizedContext(base: Context): Context {
            val tag = SellReadyPreferences(base).language.tag ?: return base
            val locale = Locale.forLanguageTag(tag)
            val configuration = Configuration(base.resources.configuration).apply { setLocale(locale) }
            return base.createConfigurationContext(configuration)
        }
    }
}
