package org.openhab.habdroid.wear.util

import android.app.LocaleManager
import android.content.ComponentName
import android.content.Context
import android.os.LocaleList
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import org.openhab.habdroid.wear.complication.OpenHabComplicationService
import org.openhab.habdroid.wear.shared.SupportedLanguages
import org.openhab.habdroid.wear.tile.OpenHabTileService

/**
 * The per-app language, kept by the system [LocaleManager] (it persists the choice across restarts).
 * An empty tag stands for the system language.
 */
object AppLanguage {
    /** The tag of the app language set through [apply], or an empty string for the system language. */
    fun currentTag(context: Context): String {
        val locales = context.getSystemService(LocaleManager::class.java)?.applicationLocales ?: return ""
        if (locales.isEmpty) return ""
        return SupportedLanguages.normalize(locales[0].toLanguageTag())
    }

    /**
     * Sets the app language to [tag] (empty = system language) and refreshes the tile and complications
     * so their text follows. Does nothing if the language is already set.
     */
    fun apply(context: Context, tag: String) {
        val wanted = SupportedLanguages.normalize(tag)
        if (wanted == currentTag(context)) return
        context.getSystemService(LocaleManager::class.java)
            ?.applicationLocales = LocaleList.forLanguageTags(wanted)
        refreshSurfaces(context)
    }

    private fun refreshSurfaces(context: Context) {
        TileService.getUpdater(context).requestUpdate(OpenHabTileService::class.java)
        ComplicationDataSourceUpdateRequester.create(
            context, ComponentName(context, OpenHabComplicationService::class.java)
        ).requestUpdateAll()
    }
}
