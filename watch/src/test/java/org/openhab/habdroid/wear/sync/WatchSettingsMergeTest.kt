package org.openhab.habdroid.wear.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.openhab.habdroid.wear.shared.sync.WatchSettingsPayload

class WatchSettingsMergeTest {

    private val base = WatchSettingsPayload(
        configTimestamp = "2026-01-01T00:00:00Z",
        screenWidthDp = 192,
        appVersion = "1.9.10",
        appVersionCode = 42,
        hasSpeaker = true
    )

    @Test
    fun mergeKeepsStatusFieldsAndAppliesSettings() {
        val transformed = base.copy(
            notificationReadAloudEnabled = true,
            speechRate = 1.5f,
            // Status fields in the transform result must be ignored.
            configTimestamp = "bogus",
            screenWidthDp = 1,
            appVersion = "0.0.0",
            appVersionCode = 1,
            hasSpeaker = false
        )

        val merged = WatchSettingsDataStore.mergeSettings(base, transformed)

        assertTrue(merged.notificationReadAloudEnabled)
        assertEquals(1.5f, merged.speechRate, 0f)
        assertEquals(base.configTimestamp, merged.configTimestamp)
        assertEquals(base.screenWidthDp, merged.screenWidthDp)
        assertEquals(base.appVersion, merged.appVersion)
        assertEquals(base.appVersionCode, merged.appVersionCode)
        assertEquals(base.hasSpeaker, merged.hasSpeaker)
    }

    @Test
    fun mergedChangeIsNotEqualToOldSettings() {
        val merged = WatchSettingsDataStore.mergeSettings(base, base.copy(readAloudEnabled = true))
        assertFalse(merged.settingsEqual(base))
        assertTrue(merged.settingsEqual(merged.copy(configTimestamp = "x")))
    }
}
