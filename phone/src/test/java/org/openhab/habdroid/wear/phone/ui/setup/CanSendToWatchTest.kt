package org.openhab.habdroid.wear.phone.ui.setup

import org.openhab.habdroid.wear.phone.R
import org.openhab.habdroid.wear.phone.util.UiText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** H26 E: Sync to Watch depends on a saved Main Server URL, not on a stored password. */
class CanSendToWatchTest {

    private val ready = SetupUiState(
        watchStatus = WatchStatus.Connected,
        hasStoredServerUrl = true,
        hasStoredPassword = false
    )

    @Test
    fun storedUrlWithoutPassword_canSend() {
        assertTrue(ready.canSendToWatch)
        assertNull(ready.sendToWatchBlockedReason)
    }

    @Test
    fun noStoredUrlAndNoTest_isBlockedWithServerReason() {
        val state = ready.copy(hasStoredServerUrl = false)
        assertFalse(state.canSendToWatch)
        assertEquals(UiText.res(R.string.send_blocked_configure_server), state.sendToWatchBlockedReason)
    }

    @Test
    fun successfulTestWithoutStoredUrl_canSend() {
        val state = ready.copy(hasStoredServerUrl = false, connectionStatus = ConnectionStatus.Success)
        assertTrue(state.canSendToWatch)
    }

    @Test
    fun noWatch_isBlockedWithWatchReason() {
        val state = ready.copy(watchStatus = WatchStatus.NotFound)
        assertFalse(state.canSendToWatch)
        assertEquals(UiText.res(R.string.send_blocked_connect_watch), state.sendToWatchBlockedReason)
    }

    @Test
    fun appNotInstalled_isBlocked() {
        val state = ready.copy(watchStatus = WatchStatus.AppNotInstalled)
        assertFalse(state.canSendToWatch)
        assertEquals(UiText.res(R.string.send_blocked_install_watch), state.sendToWatchBlockedReason)
    }

    @Test
    fun versionMismatch_isBlockedWithUpdateReason() {
        val state = ready.copy(watchVersionMismatch = true)
        assertFalse(state.canSendToWatch)
        assertEquals(UiText.res(R.string.send_blocked_update_watch), state.sendToWatchBlockedReason)
    }

    @Test
    fun sending_isDisabledWithoutReason() {
        val state = ready.copy(syncResult = SyncResult.Sending)
        assertFalse(state.canSendToWatch)
        assertNull(state.sendToWatchBlockedReason)
    }
}
