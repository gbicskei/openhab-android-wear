package org.openhab.habdroid.wear.data.api

/**
 * Decides whether a default-network callback means the default network *changed* (e.g. Samsung's
 * WearWifiMediator switching from the Bluetooth proxy to Wi-Fi), as opposed to the initial
 * callback after registering. Pure; the caller passes any stable network identifier.
 */
class NetworkChangeTracker {
    private var current: Any? = null
    private var lostSinceLast = false

    /** @return true if [network] replaces a different default network or follows a loss. */
    @Synchronized
    fun onAvailable(network: Any): Boolean {
        val changed = (current != null && current != network) || (current == null && lostSinceLast)
        current = network
        lostSinceLast = false
        return changed
    }

    @Synchronized
    fun onLost(network: Any) {
        if (current == network) current = null
        lostSinceLast = true
    }

    @Synchronized
    fun reset() {
        current = null
        lostSinceLast = false
    }
}
