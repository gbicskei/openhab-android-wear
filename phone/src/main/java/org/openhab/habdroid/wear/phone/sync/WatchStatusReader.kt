package org.openhab.habdroid.wear.phone.sync

import org.openhab.habdroid.wear.phone.util.AppLog
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads the watch status from the unified DataItem written by the watch via WatchSettingsDataStore.
 *
 * DataItem path: /openhab/watch-settings; the watch's item is read via [WatchSettingsDataItemClient.read]
 * Status fields (watch writes, phone reads):
 *   - configTimestamp: latest config timestamp the watch has loaded
 *   - theme: current watch theme name
 *   - screenWidthDp: watch screen width in dp
 *   - appVersion: watch app version
 *
 * Used by:
 * - HomeScreen: compare configTimestamp with server's latest to show out-of-sync indicator
 * - TileDesignScreen: read current watch theme to set the theme selector
 * - DebugLogViewModel: read watch info for debug log export header
 */
@Singleton
class WatchStatusReader @Inject constructor(
    private val settingsClient: WatchSettingsDataItemClient
) {
    companion object {
        private const val TAG = "WatchStatusReader"
    }

    /**
     * Read the watch status from the unified settings DataItem.
     * Returns null if no DataItem exists (watch hasn't synced yet).
     */
    suspend fun readStatus(): WatchStatus? {
        val payload = settingsClient.read()
        val result = payload?.let {
            WatchStatus(
                configTimestamp = it.configTimestamp.ifBlank { null },
                theme = it.theme.ifBlank { null },
                screenWidthDp = it.screenWidthDp.takeIf { w -> w > 0 },
                appVersion = it.appVersion.ifBlank { null },
                appVersionCode = it.appVersionCode.takeIf { c -> c > 0 }
            )
        }
        AppLog.d(TAG, "Read status: $result")
        return result
    }

    /**
     * Read just the watch theme. Convenience method for the tile editor.
     */
    suspend fun readTheme(): String? {
        return readStatus()?.theme
    }

    /**
     * Read the watch screen width in dp. Returns null if never synced.
     */
    suspend fun readScreenWidthDp(): Int? {
        return readStatus()?.screenWidthDp
    }

    /**
     * Read just the config timestamp. Convenience method for sync detection.
     */
    suspend fun readConfigTimestamp(): String? {
        return readStatus()?.configTimestamp
    }
}

/**
 * Watch status data read from the DataClient.
 */
data class WatchStatus(
    val configTimestamp: String?,
    val theme: String?,
    val screenWidthDp: Int? = null,
    val appVersion: String? = null,
    val appVersionCode: Int? = null
)
