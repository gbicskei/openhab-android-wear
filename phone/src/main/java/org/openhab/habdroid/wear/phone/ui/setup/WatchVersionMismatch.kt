package org.openhab.habdroid.wear.phone.ui.setup

import org.openhab.habdroid.wear.phone.R
import org.openhab.habdroid.wear.phone.util.UiText
import org.openhab.habdroid.wear.shared.sync.VersionCompat

/**
 * Pure derivation of the "watch version mismatch" banner state.
 * Depends only on the current connection and last reported watch version, so it
 * stays correct across disconnect/reconnect even if the version value is unchanged.
 */
internal fun computeWatchVersionMismatch(
    watchConnected: Boolean,
    watchVersion: String?,
    phoneVersion: String
): Boolean {
    if (!watchConnected || watchVersion == null) return false
    return VersionCompat.shouldBlockSync(phoneVersion, watchVersion)
}

/** Sync result shown when Save & Sync is blocked by an incompatible watch app version. */
internal val VERSION_MISMATCH_SYNC_MESSAGE: UiText = UiText.res(R.string.sync_version_mismatch)
