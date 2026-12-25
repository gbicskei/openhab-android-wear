package org.openhab.habdroid.wear.phone.sync

import android.content.Intent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import org.openhab.habdroid.wear.phone.ui.MainActivity
import org.openhab.habdroid.wear.shared.sync.SyncConstants
import org.openhab.habdroid.wear.shared.sync.WatchSettingsPayload

/**
 * Listens for messages and DataItem changes from the watch via Data Layer.
 *
 * Messages: "open app" request, version response.
 * DataItem: /openhab/watch-settings — reads appVersion and theme from watch writes.
 */
class PhoneWearListenerService : WearableListenerService() {

    override fun onMessageReceived(messageEvent: MessageEvent) {
        when (messageEvent.path) {
            PATH_OPEN_APP -> {
                val intent = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                startActivity(intent)
            }
            SyncConstants.PATH_VERSION_RESPONSE -> {
                val watchVersionName = String(messageEvent.data, Charsets.UTF_8)
                WatchVersionHolder.update(watchVersionName)
            }
            else -> super.onMessageReceived(messageEvent)
        }
    }

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        for (event in dataEvents) {
            if (event.type == DataEvent.TYPE_CHANGED &&
                event.dataItem.uri.path == WatchSettingsPayload.DATA_PATH
            ) {
                val dataMap = DataMapItem.fromDataItem(event.dataItem).dataMap
                val appVersion = dataMap.getString(WatchSettingsPayload.KEY_APP_VERSION)
                if (!appVersion.isNullOrBlank()) {
                    WatchVersionHolder.update(appVersion)
                }
                val theme = dataMap.getString(WatchSettingsPayload.KEY_THEME)
                if (!theme.isNullOrBlank()) {
                    ThemeHolder.update(theme, applicationContext)
                }
                // The phone's own item also arrives here; only the watch's choice is applied.
                if (dataMap.containsKey(WatchSettingsPayload.KEY_APP_LANGUAGE)) {
                    val language = dataMap.getString(WatchSettingsPayload.KEY_APP_LANGUAGE, "")
                    val host = event.dataItem.uri.host
                    Wearable.getNodeClient(this).localNode.addOnSuccessListener { local ->
                        if (host != local.id) LanguageHolder.update(language, applicationContext)
                    }
                }
            }
        }
    }

    companion object {
        const val PATH_OPEN_APP = "/openhab/open-app"
    }
}
