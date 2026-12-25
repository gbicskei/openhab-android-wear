package org.openhab.habdroid.wear.data.api

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import dagger.hilt.android.qualifiers.ApplicationContext
import org.openhab.habdroid.wear.util.AppLog
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Process-wide default network watcher. Resets [ServerSelector] when the default network really
 * changes (Wi-Fi to mobile and back), so the next request re-races local vs cloud even when no tile
 * live connection is running. The first callback and blocked-status changes do not reset.
 */
@Singleton
class DefaultNetworkMonitor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val serverSelector: ServerSelector
) {
    private val tracker = NetworkChangeTracker()
    private var callback: ConnectivityManager.NetworkCallback? = null

    @Synchronized
    fun start() {
        if (callback != null) return
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = handleAvailable(network)
            override fun onLost(network: Network) = handleLost(network)
        }
        try {
            cm.registerDefaultNetworkCallback(cb)
            callback = cb
        } catch (e: Exception) {
            AppLog.w(TAG, "registerDefaultNetworkCallback failed: ${e.message}")
        }
    }

    internal fun handleAvailable(network: Any) {
        if (tracker.onAvailable(network)) {
            AppLog.d(TAG, "Default network changed")
            serverSelector.reset()
        }
    }

    internal fun handleLost(network: Any) = tracker.onLost(network)

    private companion object {
        const val TAG = "DefaultNetworkMonitor"
    }
}
