package org.openhab.habdroid.wear.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persists the tile page currently displayed.
 */
@Singleton
class TilePreferenceStore @Inject constructor(
    private val dataStore: DataStore<Preferences>
) {
    private companion object {
        val KEY_CURRENT_PAGE = stringPreferencesKey("tile_current_page")
    }

    /**
     * Flow of the current tile page being displayed.
     * Defaults to "main" if not set.
     */
    val currentPage: Flow<String> = dataStore.data.map { prefs ->
        prefs[KEY_CURRENT_PAGE] ?: "main"
    }

    /**
     * Set the current tile page. Called by PageNavigationActivity after auth.
     */
    suspend fun setCurrentPage(page: String) {
        dataStore.edit { prefs ->
            prefs[KEY_CURRENT_PAGE] = page
        }
    }
}
