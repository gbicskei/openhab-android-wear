package org.openhab.habdroid.wear.shared

import java.util.Locale

/**
 * Languages offered in the language pickers: English (the source language, `values/`) first, then the
 * languages the apps are translated into (left-to-right languages of the openHAB Android app).
 *
 * Each entry is a BCP-47 tag. The matching Android resource folders are the same list written with
 * Android qualifiers (`id` = `values-in`, `zh-TW` = `values-zh-rTW`, `zh-CN` = `values-zh-rCN`,
 * `pt-PT` = `values-pt`, `pt-BR` = `values-pt-rBR`). Traditional Chinese needs the region folder: Android
 * reads a plain `values-zh` as Simplified, so a Taiwanese device would not pick it.
 * The language setting ([org.openhab.habdroid.wear.shared.sync.WatchSettingsPayload.appLanguage])
 * holds one of these tags, or an empty string for the system language.
 */
object SupportedLanguages {
    val TAGS: List<String> = listOf(
        "en",
        "af", "bg", "ca", "cs", "da", "de", "el", "es", "et", "fi",
        "fr", "hi", "hr", "hu", "id", "is", "it", "ja", "ko", "lb",
        "lt", "lv", "nb", "nl", "pl", "pt-PT", "pt-BR", "ro", "ru", "sk",
        "sl", "sr", "sv", "th", "tl", "tr", "uk", "vi", "zh-TW", "zh-CN"
    )

    /** [tag] if it is a supported language, otherwise an empty string (system language). */
    fun normalize(tag: String?): String = if (tag != null && tag in TAGS) tag else ""

    /** The name of [tag] in its own language, first letter capitalised (e.g. "Deutsch"). */
    fun displayName(tag: String): String {
        val locale = Locale.forLanguageTag(tag)
        return locale.getDisplayName(locale).replaceFirstChar { it.titlecase(locale) }
    }
}
