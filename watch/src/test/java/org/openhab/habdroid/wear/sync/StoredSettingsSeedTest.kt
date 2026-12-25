package org.openhab.habdroid.wear.sync

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.openhab.habdroid.wear.data.repository.NotificationPreferenceStore
import org.openhab.habdroid.wear.data.repository.ThemeStore
import org.openhab.habdroid.wear.data.repository.TileTheme
import org.openhab.habdroid.wear.data.repository.VoicePreferenceStore
import org.openhab.habdroid.wear.shared.sync.WatchSettingsPayload

/** Startup seeding: only values the user stored on the watch override the DataItem (reinstall keeps synced settings). */
class StoredSettingsSeedTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    private fun newStore(name: String): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("$name.preferences_pb").also { it.delete() } }

    @After
    fun tearDown() {
        scope.cancel()
    }

    /** What the DataItem held before the reinstall: non-default settings plus status fields. */
    private val dataItem = WatchSettingsPayload(
        readAloudEnabled = true,
        notificationReadAloudEnabled = true,
        chimeSound = "bell",
        speechRate = 1.5f,
        theme = "GREEN",
        debugMode = true,
        configTimestamp = "7",
        appVersion = "1.10.0"
    )

    @Test
    fun nothingStored_keepsDataItemSettings() {
        assertEquals(dataItem, WatchSettingsDataStore.applyStored(dataItem, StoredSettings()))
    }

    @Test
    fun storedValuesOverrideOnlyTheirFields() {
        val seeded = WatchSettingsDataStore.applyStored(
            dataItem,
            StoredSettings(notificationReadAloudEnabled = false, theme = "BLUE")
        )
        assertEquals(false, seeded.notificationReadAloudEnabled)
        assertEquals("BLUE", seeded.theme)
        // untouched: DataItem values and status fields
        assertEquals(true, seeded.readAloudEnabled)
        assertEquals("bell", seeded.chimeSound)
        assertEquals(1.5f, seeded.speechRate, 0f)
        assertEquals(true, seeded.debugMode)
        assertEquals("7", seeded.configTimestamp)
        assertEquals("1.10.0", seeded.appVersion)
    }

    @Test
    fun storedLanguageOverridesDataItem_unsetKeepsIt() {
        val withLanguage = dataItem.copy(appLanguage = "fi")
        assertEquals("fi", WatchSettingsDataStore.applyStored(withLanguage, StoredSettings()).appLanguage)
        assertEquals("de", WatchSettingsDataStore.applyStored(withLanguage, StoredSettings(appLanguage = "de")).appLanguage)
    }

    @Test
    fun plus_laterValueWins_nullKeepsEarlier() {
        val merged = StoredSettings(readAloudEnabled = true, chimeSound = "bell")
            .plus(StoredSettings(chimeSound = "none", debugMode = false))
        assertEquals(true, merged.readAloudEnabled)
        assertEquals("none", merged.chimeSound)
        assertEquals(false, merged.debugMode)
        assertNull(merged.theme)
    }

    @Test
    fun freshStores_reportNothingStored() = runBlocking {
        val voice = VoicePreferenceStore(newStore("voice")).storedSettings()
        val notif = NotificationPreferenceStore(newStore("notif")).storedSettings()
        val theme = ThemeStore(newStore("tile")).storedThemeName()
        assertEquals(StoredSettings(), voice.plus(notif))
        assertNull(theme)
        // Reinstall: empty stores leave the DataItem settings in place
        assertEquals(dataItem, WatchSettingsDataStore.applyStored(dataItem, voice.plus(notif).copy(theme = theme)))
    }

    @Test
    fun writtenStoreValues_areReported() = runBlocking {
        val voiceStore = VoicePreferenceStore(newStore("voice2"))
        val notifStore = NotificationPreferenceStore(newStore("notif2"))
        val themeStore = ThemeStore(newStore("tile2"))
        voiceStore.setTtsSpeechRate(0.75f)
        notifStore.setReadAloudEnabled(false)
        themeStore.setTheme(TileTheme.PURPLE)
        val stored = voiceStore.storedSettings().plus(notifStore.storedSettings())
        assertEquals(0.75f, stored.speechRate!!, 0f)
        assertEquals(false, stored.notificationReadAloudEnabled)
        assertNull(stored.readAloudEnabled)
        assertEquals("PURPLE", themeStore.storedThemeName())
    }
}
