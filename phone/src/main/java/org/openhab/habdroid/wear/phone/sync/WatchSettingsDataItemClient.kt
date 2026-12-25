package org.openhab.habdroid.wear.phone.sync

import android.content.Context
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import org.openhab.habdroid.wear.phone.util.AppLog
import org.openhab.habdroid.wear.shared.sync.WatchSettingsPayload
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phone-side client for the shared watch settings DataItem.
 *
 * Reads: the watch's item (settings + status; instant, offline-capable — no round-trip to watch needed).
 * Writes: settings fields only into the phone's own item (phone never writes status fields — those
 * are watch-owned).
 *
 * After writing, the watch receives an onDataChanged callback and applies the new settings.
 */
@Singleton
class WatchSettingsDataItemClient @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dataLayerSender: PhoneDataLayerSender
) {
    companion object {
        private const val TAG = "WatchSettingsDI"
    }

    private val dataClient: DataClient by lazy { Wearable.getDataClient(context) }

    /**
     * Read the watch's settings + status.
     *
     * The phone and the watch each own a separate DataItem at this path (URI host = writer node id).
     * The watch's item is authoritative: it is the one the watch keeps current and the one that holds
     * the status fields. If the connected watch node is unknown, the newest item by
     * [WatchSettingsPayload.writtenAt] is used (see [WatchSettingsPayload.selectAuthoritative]).
     * Returns null if no DataItem exists yet (watch has never synced).
     */
    suspend fun read(): WatchSettingsPayload? {
        return try {
            val watchNodeId = dataLayerSender.getConnectedWatch()?.id
            val dataItems = dataClient.getDataItems(
                android.net.Uri.parse("wear://${WatchSettingsPayload.DATA_PATH}")
            ).await()
            try {
                val items = dataItems.map { item ->
                    WatchSettingsPayload.Companion.SettingsItem(
                        host = item.uri.host,
                        payload = WatchSettingsPayload.fromDataMap(DataMapItem.fromDataItem(item).dataMap)
                    )
                }
                WatchSettingsPayload.selectAuthoritative(items, watchNodeId)?.payload
            } finally {
                dataItems.release()
            }
        } catch (e: Exception) {
            AppLog.w(TAG, "Failed to read watch settings DataItem", e)
            null
        }
    }

    /**
     * Live updates of the watch's settings item while collected. Changes written by this phone are
     * skipped (their source node is the local node); the listener is removed when the collector
     * is cancelled.
     */
    fun observeWatchChanges(): Flow<WatchSettingsPayload> = callbackFlow {
        val localNodeId = try {
            Wearable.getNodeClient(context).localNode.await().id
        } catch (e: Exception) {
            AppLog.w(TAG, "Failed to read local node id", e)
            null
        }
        val listener = DataClient.OnDataChangedListener { events ->
            for (event in events) {
                if (event.type != DataEvent.TYPE_CHANGED) continue
                val uri = event.dataItem.uri
                if (uri.path != WatchSettingsPayload.DATA_PATH) continue
                if (localNodeId != null && uri.host == localNodeId) continue
                val payload = WatchSettingsPayload.fromDataMap(DataMapItem.fromDataItem(event.dataItem).dataMap)
                trySend(payload)
            }
        }
        dataClient.addListener(listener)
        awaitClose { dataClient.removeListener(listener) }
    }

    /**
     * Write settings to the phone's own DataItem. The watch will receive onDataChanged and apply them.
     *
     * IMPORTANT: This preserves the watch-owned status fields by reading the watch's item
     * first, then merging in the new settings. If no DataItem exists, status fields default.
     * Every write carries a fresh [WatchSettingsPayload.writtenAt], so repeating a value
     * (A→B→A) is still a DataItem change and fires onDataChanged on the watch.
     */
    suspend fun writeSettings(settings: WatchSettingsPayload): Result<Unit> = runCatching {
        // Read current to preserve watch-owned status fields
        val current = read()
        val merged = if (current != null) {
            settings.copy(
                configTimestamp = current.configTimestamp,
                screenWidthDp = current.screenWidthDp,
                appVersion = current.appVersion,
                appVersionCode = current.appVersionCode,
                hasSpeaker = current.hasSpeaker
            )
        } else {
            settings // No existing DataItem — status fields will be defaults until watch writes
        }.copy(writtenAt = System.currentTimeMillis())
        val request = PutDataMapRequest.create(WatchSettingsPayload.DATA_PATH).apply {
            merged.toDataMap(dataMap)
        }.asPutDataRequest().setUrgent()
        dataClient.putDataItem(request).await()
        AppLog.d(TAG, "Settings written to DataItem: theme=${merged.theme}, debug=${merged.debugMode}")
    }

    /**
     * Publish a language change made outside the settings screen (system "App languages" screen).
     * Does nothing if the watch has not synced yet; the watch then picks the language up on its first sync.
     */
    suspend fun writeAppLanguage(tag: String): Result<Unit> {
        val current = read() ?: return Result.success(Unit)
        if (current.appLanguage == tag) return Result.success(Unit)
        return writeSettings(current.copy(appLanguage = tag))
    }

    /**
     * Read just the config timestamp. Convenience for sync detection.
     */
    suspend fun readConfigTimestamp(): String? = read()?.configTimestamp

    /**
     * Read just the theme. Convenience for tile editor.
     */
    suspend fun readTheme(): String? = read()?.theme

    /**
     * Read the watch screen width in dp.
     */
    suspend fun readScreenWidthDp(): Int? = read()?.screenWidthDp?.takeIf { it > 0 }

    /**
     * Read the watch app version.
     */
    suspend fun readAppVersion(): String? = read()?.appVersion?.takeIf { it.isNotBlank() }

    /**
     * Read whether the watch has a speaker.
     */
    suspend fun readHasSpeaker(): Boolean = read()?.hasSpeaker ?: true
}
