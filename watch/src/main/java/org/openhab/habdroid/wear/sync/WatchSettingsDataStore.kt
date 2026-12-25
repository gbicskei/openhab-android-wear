package org.openhab.habdroid.wear.sync

import android.content.Context
import android.content.pm.PackageManager
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import org.openhab.habdroid.wear.data.repository.CredentialStore
import org.openhab.habdroid.wear.data.repository.NotificationPreferenceStore
import org.openhab.habdroid.wear.data.repository.ThemeStore
import org.openhab.habdroid.wear.data.repository.TileTheme
import org.openhab.habdroid.wear.data.repository.VoicePreferenceStore
import org.openhab.habdroid.wear.BuildConfig
import org.openhab.habdroid.wear.shared.SupportedLanguages
import org.openhab.habdroid.wear.shared.sync.WatchSettingsPayload
import org.openhab.habdroid.wear.util.AppLanguage
import org.openhab.habdroid.wear.util.AppLog
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bidirectional DataItem store for watch settings + status.
 *
 * Path: /openhab/watch-settings. The watch writes its own item (URI host = its node id); the phone
 * writes a separate one. The watch reads its own item as its state and treats the phone's item only
 * as incoming changes (plus as a restore source when it has no item of its own).
 *
 * The watch owns the full state in memory. Every mutation writes the complete DataItem
 * atomically — no partial updates. The phone reads it instantly (offline-capable) and
 * writes settings fields back when the user changes them (watch applies via onDataChanged).
 *
 * Field ownership:
 * - Settings (voice, notifications, theme, debug): written by the phone (watch applies them via
 *   onDataChanged) and by the watch's own settings screens (write-back)
 * - Status (configTimestamp, screenWidthDp, appVersion, hasSpeaker): watch writes → phone reads
 */
@Singleton
class WatchSettingsDataStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val voicePreferenceStore: VoicePreferenceStore,
    private val notificationPreferenceStore: NotificationPreferenceStore,
    private val themeStore: ThemeStore,
    private val credentialStore: CredentialStore
) {
    companion object {
        private const val TAG = "WatchSettingsDS"

        /** Legacy DataItem path from pre-unified versions. Cleaned up on first launch. */
        private const val LEGACY_STATUS_PATH = "/openhab/status"

        /**
         * Overrides the settings fields of [base] with the values the user actually stored on the
         * watch. Keys that were never written (fresh install, reinstall) keep the [base] value, so
         * settings still held by the DataItem survive a reinstall instead of being reset to defaults.
         */
        internal fun applyStored(base: WatchSettingsPayload, stored: StoredSettings): WatchSettingsPayload = base.copy(
            voiceCommandsEnabled = stored.voiceCommandsEnabled ?: base.voiceCommandsEnabled,
            readAloudEnabled = stored.readAloudEnabled ?: base.readAloudEnabled,
            useServerTts = stored.useServerTts ?: base.useServerTts,
            serverTtsVoice = stored.serverTtsVoice ?: base.serverTtsVoice,
            speechRate = stored.speechRate ?: base.speechRate,
            pitch = stored.pitch ?: base.pitch,
            notificationsEnabled = stored.notificationsEnabled ?: base.notificationsEnabled,
            notificationReadAloudEnabled = stored.notificationReadAloudEnabled ?: base.notificationReadAloudEnabled,
            chimeEnabled = stored.chimeEnabled ?: base.chimeEnabled,
            chimeSound = stored.chimeSound ?: base.chimeSound,
            minReadAloudPriority = stored.minReadAloudPriority ?: base.minReadAloudPriority,
            theme = stored.theme ?: base.theme,
            appLanguage = stored.appLanguage ?: base.appLanguage,
            debugMode = stored.debugMode ?: base.debugMode
        )

        /** What to do with a change event of the settings DataItem. */
        internal enum class IncomingAction { IGNORE, REASSERT_STATUS, APPLY_SETTINGS }

        /**
         * True if the DataItem was written by this device. A DataItem URI host is the node id of the
         * writer, so a change event of our own write is recognised by its source, not by its content.
         */
        internal fun isOwnWrite(sourceHost: String?, localNodeId: String?): Boolean =
            localNodeId != null && sourceHost == localNodeId

        /**
         * Decide how to handle a change event for the settings DataItem.
         * - Local node id unknown: ignore. Without it the watch's own echo can't be told from a
         *   phone write and would revert the watch to an older value; [localNodeId] is asked again
         *   on the next event.
         * - Our own write: ignore (the state is already applied).
         * - A phone write with different settings: apply it, whatever the watch changed meanwhile.
         * - A phone write with the same settings but stale watch-owned status fields (the phone
         *   read-modify-wrote an old DataItem): re-assert the watch status.
         */
        internal fun classifyIncoming(
            sourceHost: String?,
            localNodeId: String?,
            incoming: WatchSettingsPayload,
            current: WatchSettingsPayload
        ): IncomingAction = when {
            localNodeId == null -> IncomingAction.IGNORE
            isOwnWrite(sourceHost, localNodeId) -> IncomingAction.IGNORE
            !incoming.settingsEqual(current) -> IncomingAction.APPLY_SETTINGS
            incoming.appVersion != current.appVersion ||
                incoming.appVersionCode != current.appVersionCode ||
                incoming.configTimestamp != current.configTimestamp ||
                incoming.screenWidthDp != current.screenWidthDp -> IncomingAction.REASSERT_STATUS
            else -> IncomingAction.IGNORE
        }

        /**
         * Take only the settings fields from [updated] and keep the status fields
         * (configTimestamp, screenWidthDp, appVersion, hasSpeaker, ...) of [base].
         */
        internal fun mergeSettings(
            base: WatchSettingsPayload,
            updated: WatchSettingsPayload
        ): WatchSettingsPayload = base.copy(
            voiceCommandsEnabled = updated.voiceCommandsEnabled,
            readAloudEnabled = updated.readAloudEnabled,
            useServerTts = updated.useServerTts,
            serverTtsVoice = updated.serverTtsVoice,
            speechRate = updated.speechRate,
            pitch = updated.pitch,
            notificationsEnabled = updated.notificationsEnabled,
            notificationReadAloudEnabled = updated.notificationReadAloudEnabled,
            chimeEnabled = updated.chimeEnabled,
            chimeSound = updated.chimeSound,
            minReadAloudPriority = updated.minReadAloudPriority,
            theme = updated.theme,
            appLanguage = updated.appLanguage,
            debugMode = updated.debugMode
        )
    }

    private val dataClient: DataClient by lazy { Wearable.getDataClient(context) }

    /** Whether this device has a speaker (cached at startup). */
    private val hasSpeaker: Boolean by lazy {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_AUDIO_OUTPUT)
    }

    @Volatile
    private var cachedLocalNodeId: String? = null

    /** Node id of this watch, as it appears in the host of the DataItems it writes. Null if unavailable. */
    suspend fun localNodeId(): String? {
        cachedLocalNodeId?.let { return it }
        return try {
            Wearable.getNodeClient(context).localNode.await().id.also { cachedLocalNodeId = it }
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Failed to read local node id", e)
            null
        }
    }

    /**
     * In-memory current state. Read without locking (volatile snapshot); every mutation goes
     * through [mutate], which serialises mutate-and-write so DataItem writes keep their order.
     */
    @Volatile
    var current: WatchSettingsPayload = WatchSettingsPayload(
        appVersion = BuildConfig.VERSION_NAME,
        appVersionCode = BuildConfig.VERSION_CODE,
        hasSpeaker = true // will be updated in init
    )
        private set

    private val mutex = Mutex()

    /**
     * Completed by [initialize]. Mutations wait for it, so nothing publishes the default payload
     * (empty theme, default settings) before the persisted state has been loaded.
     */
    private val initialized = CompletableDeferred<Unit>()

    /** Suspends until [initialize] has finished (successfully or not). */
    suspend fun awaitInitialized() = initialized.await()

    /**
     * Initialize from the existing DataItem (if any) and the watch preference stores. Call once on
     * app startup. Values stored in the preference stores win over the DataItem's settings fields
     * (values changed on the watch before write-back existed were never published); keys that were
     * never stored keep the DataItem value, so a reinstall restores the synced settings. Status
     * fields are refreshed (version, speaker).
     */
    suspend fun initialize() {
        try {
            mutex.withLock {
                val existing = readFromDataItem()
                val base = (existing ?: WatchSettingsPayload()).copy(
                    appVersion = BuildConfig.VERSION_NAME,
                    appVersionCode = BuildConfig.VERSION_CODE,
                    hasSpeaker = hasSpeaker
                )
                val stored = readStoredSettings()
                val next = stored?.let { applyStored(base, it) } ?: base
                // Settings the DataItem supplies for keys never stored on this install (reinstall)
                // must also reach the stores the watch reads at runtime, or the watch would show
                // one value and use another.
                if (existing != null && stored != null) restoreUnstored(next, stored)
                current = next
                publish(next)
            }
            AppLog.d(TAG, "Initialized: theme=${current.theme}, debug=${current.debugMode}, configTs=${current.configTimestamp}")
        } finally {
            initialized.complete(Unit)
        }
        // Re-assert after a delay to overwrite any phone write that raced with our init.
        // The phone may sync settings immediately when it detects the watch reconnecting,
        // reading stale status (e.g. old appVersion) before our write above has propagated.
        kotlinx.coroutines.delay(3000)
        writeToDataItem()
        // Clean up legacy DataItem from previous app versions (was /openhab/status)
        deleteLegacyDataItem()
    }

    /** Writes the [next] value of every settings field that [stored] doesn't hold into its preference store. */
    private suspend fun restoreUnstored(next: WatchSettingsPayload, stored: StoredSettings) {
        try {
            if (stored.voiceCommandsEnabled == null) voicePreferenceStore.setVoiceCommandsEnabled(next.voiceCommandsEnabled)
            if (stored.readAloudEnabled == null) voicePreferenceStore.setVoiceResponseSpoken(next.readAloudEnabled)
            if (stored.useServerTts == null) voicePreferenceStore.setServerTtsEnabled(next.useServerTts)
            if (stored.serverTtsVoice == null) voicePreferenceStore.setServerTtsVoice(next.serverTtsVoice)
            if (stored.speechRate == null) voicePreferenceStore.setTtsSpeechRate(next.speechRate)
            if (stored.pitch == null) voicePreferenceStore.setTtsPitch(next.pitch)
            if (stored.notificationsEnabled == null) notificationPreferenceStore.setNotificationsEnabled(next.notificationsEnabled)
            if (stored.notificationReadAloudEnabled == null) {
                notificationPreferenceStore.setReadAloudEnabled(next.notificationReadAloudEnabled)
            }
            if (stored.chimeEnabled == null) notificationPreferenceStore.setChimeEnabled(next.chimeEnabled)
            if (stored.chimeSound == null) notificationPreferenceStore.setChimeSound(next.chimeSound)
            if (stored.minReadAloudPriority == null) notificationPreferenceStore.setMinReadAloudPriority(next.minReadAloudPriority)
            if (stored.theme == null && next.theme.isNotBlank()) {
                themeStore.setTheme(TileTheme.fromName(next.theme))
                // The tile may already have rendered with the default theme
                androidx.wear.tiles.TileService.getUpdater(context)
                    .requestUpdate(org.openhab.habdroid.wear.tile.OpenHabTileService::class.java)
            }
            if (stored.appLanguage == null) AppLanguage.apply(context, next.appLanguage)
            if (stored.debugMode == null) {
                credentialStore.setDebugMode(next.debugMode)
                AppLog.debugMode = next.debugMode
            }
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Failed to restore settings from the DataItem into the preference stores", e)
        }
    }

    /** Values explicitly stored in the watch preference stores; null if they can't be read. */
    private suspend fun readStoredSettings(): StoredSettings? = try {
        voicePreferenceStore.storedSettings()
            .plus(notificationPreferenceStore.storedSettings())
            .copy(
                theme = themeStore.storedThemeName(),
                // Unset (system language) is not a stored choice; the DataItem value is kept then.
                appLanguage = AppLanguage.currentTag(context).ifEmpty { null },
                debugMode = credentialStore.getStoredDebugMode())
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLog.w(TAG, "Failed to read preference stores, keeping DataItem settings", e)
        null
    }

    /**
     * Delete the legacy /openhab/status DataItem left over from pre-unified versions.
     * The phone's WatchStatusReader previously read from this path; it now reads from
     * [WatchSettingsPayload.DATA_PATH]. Stale data at the old path caused the phone to
     * show incorrect app version and permanent "out of sync" status.
     */
    private suspend fun deleteLegacyDataItem() {
        try {
            val uri = android.net.Uri.Builder()
                .scheme("wear")
                .path(LEGACY_STATUS_PATH)
                .authority("*")
                .build()
            val deleted = dataClient.deleteDataItems(uri).await()
            if (deleted > 0) {
                AppLog.d(TAG, "Deleted $deleted legacy DataItem(s) at $LEGACY_STATUS_PATH")
            }
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Failed to delete legacy DataItem", e)
        }
    }

    /**
     * Applies [transform] to [current] and publishes the result, under one lock and only after
     * [initialize]. A transform returning null (or the unchanged state) publishes nothing.
     */
    private suspend fun mutate(transform: (WatchSettingsPayload) -> WatchSettingsPayload?) {
        initialized.await()
        mutex.withLock {
            val next = transform(current) ?: return
            if (next == current) return
            current = next
            publish(next)
        }
    }

    // ─── Settings mutations ───

    /**
     * Apply settings received from the phone (via onDataChanged).
     * Only updates settings fields — preserves watch-owned status fields.
     * Writes back to DataItem so the merged state (settings + status) persists.
     */
    suspend fun applySettingsFromPhone(incoming: WatchSettingsPayload) {
        mutate { mergeSettings(it, incoming) }
        AppLog.d(TAG, "Applied settings from phone: theme=${current.theme}, debug=${current.debugMode}")
    }

    /**
     * Apply a watch-side settings change and publish it to the DataItem.
     * Only settings fields of the transform result are kept; status fields stay untouched.
     */
    suspend fun updateSettings(transform: (WatchSettingsPayload) -> WatchSettingsPayload) {
        mutate { mergeSettings(it, transform(it)) }
    }

    // ─── Status mutations (watch-owned, triggers DataItem write) ───

    /**
     * Update config timestamp after a successful tile config load.
     */
    suspend fun writeConfigTimestamp(timestamp: String) {
        mutate { it.copy(configTimestamp = timestamp) }
    }

    /**
     * Update screen width after first tile request.
     */
    suspend fun writeScreenWidthDp(widthDp: Int) {
        if (widthDp <= 0) return
        mutate { it.copy(screenWidthDp = widthDp) }
    }

    /**
     * Update theme (watch-side change, e.g. from on-watch theme picker).
     */
    suspend fun writeTheme(theme: String) {
        if (theme.isBlank()) return
        updateSettings { it.copy(theme = theme) }
    }

    /**
     * Update the app language (watch-side change from the language picker). Empty = system language.
     */
    suspend fun writeAppLanguage(tag: String) {
        updateSettings { it.copy(appLanguage = SupportedLanguages.normalize(tag)) }
    }

    /**
     * Update debug mode on the watch side.
     */
    suspend fun writeDebugMode(enabled: Boolean) {
        updateSettings { it.copy(debugMode = enabled) }
    }

    /**
     * Re-publish the full current state (e.g. to re-assert status fields after a stale phone write).
     */
    suspend fun writeToDataItem() {
        initialized.await()
        mutex.withLock { publish(current) }
    }

    /** Writes [snapshot] to the DataItem. Callers hold [mutex]. */
    private suspend fun publish(snapshot: WatchSettingsPayload) {
        try {
            val request = PutDataMapRequest.create(WatchSettingsPayload.DATA_PATH).apply {
                snapshot.copy(writtenAt = System.currentTimeMillis()).toDataMap(dataMap)
            }.asPutDataRequest().setUrgent()
            dataClient.putDataItem(request).await()
            AppLog.d(TAG, "DataItem written: configTs=${snapshot.configTimestamp}, theme=${snapshot.theme}")
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Failed to write DataItem", e)
        }
    }

    // ─── Read ───

    /**
     * Read the authoritative DataItem from the Wearable DataClient.
     * The watch's own item (URI host = [localNodeId]) is its state; the phone's item is only used
     * when the watch has none, e.g. after a reinstall (see [WatchSettingsPayload.selectAuthoritative]).
     * Returns null if no DataItem exists yet.
     */
    private suspend fun readFromDataItem(): WatchSettingsPayload? {
        return try {
            val localNode = localNodeId()
            val dataItems = dataClient.getDataItems(
                android.net.Uri.parse("wear://${WatchSettingsPayload.DATA_PATH}")
            ).await()
            val result = try {
                val items = dataItems.map { item ->
                    WatchSettingsPayload.Companion.SettingsItem(
                        host = item.uri.host,
                        payload = WatchSettingsPayload.fromDataMap(DataMapItem.fromDataItem(item).dataMap)
                    )
                }
                WatchSettingsPayload.selectAuthoritative(items, localNode)?.payload
            } finally {
                dataItems.release()
            }
            result
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Failed to read DataItem", e)
            null
        }
    }
}
/**
 * Settings fields the user explicitly stored on the watch. A null field was never written, so the
 * store would only report its default.
 */
internal data class StoredSettings(
    val voiceCommandsEnabled: Boolean? = null,
    val readAloudEnabled: Boolean? = null,
    val useServerTts: Boolean? = null,
    val serverTtsVoice: String? = null,
    val speechRate: Float? = null,
    val pitch: Float? = null,
    val notificationsEnabled: Boolean? = null,
    val notificationReadAloudEnabled: Boolean? = null,
    val chimeEnabled: Boolean? = null,
    val chimeSound: String? = null,
    val minReadAloudPriority: String? = null,
    val theme: String? = null,
    val appLanguage: String? = null,
    val debugMode: Boolean? = null
) {
    /** Field-wise union; a value set in [other] wins. */
    fun plus(other: StoredSettings) = StoredSettings(
        voiceCommandsEnabled = other.voiceCommandsEnabled ?: voiceCommandsEnabled,
        readAloudEnabled = other.readAloudEnabled ?: readAloudEnabled,
        useServerTts = other.useServerTts ?: useServerTts,
        serverTtsVoice = other.serverTtsVoice ?: serverTtsVoice,
        speechRate = other.speechRate ?: speechRate,
        pitch = other.pitch ?: pitch,
        notificationsEnabled = other.notificationsEnabled ?: notificationsEnabled,
        notificationReadAloudEnabled = other.notificationReadAloudEnabled ?: notificationReadAloudEnabled,
        chimeEnabled = other.chimeEnabled ?: chimeEnabled,
        chimeSound = other.chimeSound ?: chimeSound,
        minReadAloudPriority = other.minReadAloudPriority ?: minReadAloudPriority,
        theme = other.theme ?: theme,
        appLanguage = other.appLanguage ?: appLanguage,
        debugMode = other.debugMode ?: debugMode
    )
}
