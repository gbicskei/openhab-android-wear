package org.openhab.habdroid.wear.phone.util

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import org.openhab.habdroid.wear.shared.SupportedLanguages
import java.util.Locale

/**
 * The app language of the phone app. An empty tag stands for the system language.
 *
 * The choice is kept in a plain preferences file, not in the encrypted credential store, because
 * [wrap] needs it in `attachBaseContext`, before Hilt exists, and it is not a secret.
 * On Android 13+ the system [LocaleManager] holds the same choice and is the one that wins at start,
 * so a change in the system "App languages" screen is picked up.
 */
object AppLanguage {
    private const val PREFS = "app_language"
    private const val KEY_TAG = "tag"

    /**
     * The language to use, given the stored choice and the system's per-app language.
     * [systemTag] is null where the system keeps no per-app language (before Android 13); the stored
     * choice applies then. Where it exists (empty = none set) it wins, because the user may have
     * changed it outside the app. Unsupported tags resolve to the system language.
     */
    fun resolve(stored: String, systemTag: String?): String =
        SupportedLanguages.normalize(systemTag ?: stored)

    /** The stored choice; empty = system language. */
    fun stored(context: Context): String =
        SupportedLanguages.normalize(prefs(context).getString(KEY_TAG, ""))

    /** The per-app language kept by the system (Android 13+), or null on older versions. */
    fun systemTag(context: Context): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        val locales = context.getSystemService(LocaleManager::class.java)?.applicationLocales ?: return null
        return if (locales.isEmpty) "" else SupportedLanguages.normalize(locales[0].toLanguageTag())
    }

    /** The language in effect now: [resolve] of the stored choice and the system's per-app language. */
    fun current(context: Context): String = resolve(stored(context), systemTag(context))

    /**
     * Brings the stored choice in line with the system "App languages" screen at start.
     * Returns the language in effect.
     */
    fun reconcile(context: Context): String {
        val tag = current(context)
        if (tag != stored(context)) save(context, tag)
        return tag
    }

    /**
     * Stores [tag] (empty = system language) and passes it to the system on Android 13+, which then
     * recreates the activities. Before Android 13 the caller recreates the activity.
     */
    fun apply(context: Context, tag: String) {
        val wanted = SupportedLanguages.normalize(tag)
        save(context, wanted)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && systemTag(context) != wanted) {
            context.getSystemService(LocaleManager::class.java)
                ?.applicationLocales = LocaleList.forLanguageTags(wanted)
        }
    }

    /**
     * A context whose resources use the stored language. Needed before Android 13 only; from there
     * the system applies the per-app language itself.
     */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val tag = stored(base)
        if (tag.isEmpty()) return base
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }

    private fun save(context: Context, tag: String) {
        prefs(context).edit().putString(KEY_TAG, tag).apply()
    }

    // Not applicationContext: in Application.attachBaseContext it is still null (wrap runs there).
    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
