package com.andon0v.opentorque.ui

import java.util.Locale

/**
 * Supported in-app display languages for OpenTorque.
 *
 * Adding a new language only requires:
 * 1. Adding `app/src/main/res/values-<tag>/strings.xml`
 * 2. Adding a single entry to this enum with its BCP-47 tag and native display name.
 *
 * Pure Kotlin (zero Android framework imports) so tag resolution is unit-testable on local JVM.
 */
enum class AppLanguage(
    val languageTag: String,
    val nativeDisplayName: String
) {
    SYSTEM("", ""),
    ENGLISH("en", "English"),
    BULGARIAN("bg", "Български");

    companion object {
        /**
         * Resolves a BCP-47 language tag (or comma-separated tag list such as
         * `LocaleListCompat.toLanguageTags()`) to the corresponding [AppLanguage].
         * Returns [SYSTEM] if empty or unsupported.
         */
        fun fromLanguageTag(tag: String?): AppLanguage {
            val cleaned = tag?.trim().orEmpty()
            if (cleaned.isEmpty()) return SYSTEM

            val primary = cleaned.substringBefore(',').trim()
            if (primary.isEmpty()) return SYSTEM

            val normalized = primary.replace('_', '-').lowercase(Locale.US)
            return entries.firstOrNull { entry ->
                entry.languageTag.isNotEmpty() &&
                    (normalized == entry.languageTag || normalized.startsWith("${entry.languageTag}-"))
            } ?: SYSTEM
        }
    }
}
