package org.openhab.habdroid.wear.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.openhab.habdroid.wear.shared.sync.WatchSettingsPayload

/** Fresh-install defaults of the watch stores must equal the defaults of [WatchSettingsPayload]. */
class SettingsDefaultsTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private lateinit var notificationStore: NotificationPreferenceStore
    private lateinit var voiceStore: VoicePreferenceStore

    private fun newStore(name: String): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("$name.preferences_pb").also { it.delete() } }

    @Before
    fun setup() {
        notificationStore = NotificationPreferenceStore(newStore("notif"))
        voiceStore = VoicePreferenceStore(newStore("voice"))
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun watchStoreDefaultsEqualPayloadDefaults() = runBlocking {
        val p = WatchSettingsPayload()
        assertEquals("notificationsEnabled", p.notificationsEnabled, notificationStore.notificationsEnabled.first())
        assertEquals("notificationReadAloudEnabled", p.notificationReadAloudEnabled, notificationStore.readAloudEnabled.first())
        assertEquals("chimeEnabled", p.chimeEnabled, notificationStore.chimeEnabled.first())
        assertEquals("chimeSound", p.chimeSound, notificationStore.chimeSound.first())
        assertEquals("minReadAloudPriority", p.minReadAloudPriority, notificationStore.minReadAloudPriority.first())
        assertEquals("voiceCommandsEnabled", p.voiceCommandsEnabled, voiceStore.voiceCommandsEnabled.first())
        assertEquals("readAloudEnabled", p.readAloudEnabled, voiceStore.voiceResponseSpoken.first())
        assertEquals("useServerTts", p.useServerTts, voiceStore.serverTtsEnabled.first())
        assertEquals("serverTtsVoice", p.serverTtsVoice, voiceStore.serverTtsVoice.first())
        assertEquals("speechRate", p.speechRate, voiceStore.ttsSpeechRate.first(), 0.0001f)
        assertEquals("pitch", p.pitch, voiceStore.ttsPitch.first(), 0.0001f)
    }

    @Test
    fun readAloudOffAndVoiceDefaultsAreAgreedValues() {
        val p = WatchSettingsPayload()
        assertEquals(false, p.notificationReadAloudEnabled)
        assertEquals("en-US-Wavenet-D", p.serverTtsVoice)
    }

    @Test
    fun emptyMetadataConfigParsesToPayloadDefaults() {
        // A server backup without any key (or an empty one) must restore the same defaults.
        assertEquals(WatchSettingsPayload(), WatchSettingsPayload.fromMetadataConfig(emptyMap()))
    }
}
