package com.andon0v.opentorque.ui

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

/**
 * Manages Android Per-App Language preferences via [AppCompatDelegate.setApplicationLocales].
 *
 * - Selecting [AppLanguage.SYSTEM] passes [LocaleListCompat.getEmptyLocaleList] so Android
 *   falls back cleanly to the system locale.
 * - Persists across restarts via platform `LocaleManager` on Android 13+ and
 *   `AppLocalesMetadataHolderService` (`autoStoreLocales = true`) on Android 12 and below.
 */
object LanguageManager {

    fun getCurrentLanguage(): AppLanguage {
        val locales = AppCompatDelegate.getApplicationLocales()
        if (locales.isEmpty) return AppLanguage.SYSTEM
        return AppLanguage.fromLanguageTag(locales.toLanguageTags())
    }

    fun setLanguage(language: AppLanguage) {
        val targetLocales = if (language == AppLanguage.SYSTEM || language.languageTag.isEmpty()) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(language.languageTag)
        }
        AppCompatDelegate.setApplicationLocales(targetLocales)
    }

    /**
     * Resolves the effective ISO-639 language code (`"bg"`, `"en"`, etc.) for pure-Kotlin
     * components like [com.andon0v.opentorque.obd.DtcDictionary].
     */
    fun resolveEffectiveLanguageCode(configurationLanguage: String?): String {
        val configured = getCurrentLanguage()
        if (configured != AppLanguage.SYSTEM && configured.languageTag.isNotEmpty()) {
            return configured.languageTag
        }
        return configurationLanguage
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: "en"
    }
}
