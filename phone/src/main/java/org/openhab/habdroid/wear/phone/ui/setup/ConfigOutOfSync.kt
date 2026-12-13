package org.openhab.habdroid.wear.phone.ui.setup

/**
 * Pure derivation of the "watch config out of sync" hint.
 * A missing watch configVersion means the watch has not synced yet (out of sync);
 * an unreadable server version is unknown and is reported as not out of sync.
 */
internal fun computeConfigOutOfSync(watchVersion: Int?, serverVersion: Int?): Boolean {
    if (watchVersion == null) return true
    if (serverVersion == null) return false
    return watchVersion != serverVersion
}
