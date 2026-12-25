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
    fun mergeKeepsStatusFieldsAndAppliesAllSettings() {
        // Every settings field differs from its default, so a field missing from the merge fails.
        val transformed = base.copy(
            voiceCommandsEnabled = false,
            readAloudEnabled = true,
            useServerTts = true,
            serverTtsVoice = "de-DE-Wavenet-B",
            speechRate = 1.5f,
            pitch = 0.7f,
            notificationsEnabled = false,
            notificationReadAloudEnabled = true,
            chimeEnabled = false,
            chimeSound = "bell",
            minReadAloudPriority = "high",
            theme = "BLUE",
            appLanguage = "fi",
            debugMode = true,
            // Status fields in the transform result must be ignored.
            configTimestamp = "bogus",
            screenWidthDp = 1,
            appVersion = "0.0.0",
            appVersionCode = 1,
            hasSpeaker = false
        )
        val merged = WatchSettingsDataStore.mergeSettings(base, transformed)
        assertFalse(merged.voiceCommandsEnabled)
        assertTrue(merged.readAloudEnabled)
        assertTrue(merged.useServerTts)
        assertEquals("de-DE-Wavenet-B", merged.serverTtsVoice)
        assertEquals(1.5f, merged.speechRate, 0f)
        assertEquals(0.7f, merged.pitch, 0f)
        assertFalse(merged.notificationsEnabled)
        assertTrue(merged.notificationReadAloudEnabled)
        assertFalse(merged.chimeEnabled)
        assertEquals("bell", merged.chimeSound)
        assertEquals("high", merged.minReadAloudPriority)
        assertEquals("BLUE", merged.theme)
        assertEquals("fi", merged.appLanguage)
        assertTrue(merged.debugMode)
        assertTrue(merged.settingsEqual(transformed))
        assertEquals(base.configTimestamp, merged.configTimestamp)
        assertEquals(base.screenWidthDp, merged.screenWidthDp)
        assertEquals(base.appVersion, merged.appVersion)
        assertEquals(base.appVersionCode, merged.appVersionCode)
        assertEquals(base.hasSpeaker, merged.hasSpeaker)
    }

    @Test
    fun languageChangeIsASettingsChange() {
        val merged = WatchSettingsDataStore.mergeSettings(base, base.copy(appLanguage = "de"))
        assertEquals("de", merged.appLanguage)
        assertFalse(merged.settingsEqual(base))
    }

    @Test
    fun languageSurvivesTheServerBackupRoundTrip() {
        val payload = base.copy(appLanguage = "pt-BR")
        assertEquals("pt-BR", payload.toMetadataConfig()["appLanguage"])
        assertEquals("pt-BR", WatchSettingsPayload.fromMetadataConfig(payload.toMetadataConfig()).appLanguage)
    }

    @Test
    fun unsupportedLanguageIsTreatedAsSystemLanguage() {
        val restored = WatchSettingsPayload.fromMetadataConfig(mapOf("appLanguage" to "ar"))
        assertEquals("", restored.appLanguage)
        assertEquals("", WatchSettingsPayload.fromMetadataConfig(emptyMap()).appLanguage)
    }

    @Test
    fun mergedChangeIsNotEqualToOldSettings() {
        val merged = WatchSettingsDataStore.mergeSettings(base, base.copy(readAloudEnabled = true))
        assertFalse(merged.settingsEqual(base))
        assertTrue(merged.settingsEqual(merged.copy(configTimestamp = "x")))
    }
}
