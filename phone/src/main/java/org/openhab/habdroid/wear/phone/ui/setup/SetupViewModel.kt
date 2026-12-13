package org.openhab.habdroid.wear.phone.ui.setup

import okhttp3.Credentials
import org.openhab.habdroid.wear.phone.util.AppLog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.openhab.habdroid.wear.phone.data.ConnectionTester
import org.openhab.habdroid.wear.phone.data.InvalidCredentialsException
import org.openhab.habdroid.wear.phone.data.LocalServerConfig
import org.openhab.habdroid.wear.phone.data.PhoneCredentialStore
import org.openhab.habdroid.wear.phone.data.WriteNotAllowedException
import org.openhab.habdroid.wear.phone.sync.NoNetworkException
import org.openhab.habdroid.wear.phone.sync.NoWatchConnectedException
import org.openhab.habdroid.wear.phone.sync.PhoneDataLayerSender
import org.openhab.habdroid.wear.phone.sync.WatchVersionHolder
import org.openhab.habdroid.wear.shared.model.ServerCredentials
import org.openhab.habdroid.wear.shared.sync.ConnectionPayload
import org.openhab.habdroid.wear.shared.sync.VersionCompat
import org.openhab.habdroid.wear.shared.sync.WatchSettingsPayload
import javax.inject.Inject

/**
 * Orchestrates phone-side setup flow — manages server connections (main + config),
 * credential persistence, watch sync, and config version checking.
 */
@HiltViewModel
class SetupViewModel @Inject constructor(
    private val connectionTester: ConnectionTester,
    private val dataLayerSender: PhoneDataLayerSender,
    private val credentialStore: PhoneCredentialStore,
    private val watchStatusReader: org.openhab.habdroid.wear.phone.sync.WatchStatusReader
) : ViewModel() {

    private val _uiState = MutableStateFlow(SetupUiState())
    /** True while Save & Sync waits for the user to confirm "Save anyway" in the connection warning. */
    private var pendingSyncAfterSave = false
    val uiState: StateFlow<SetupUiState> = _uiState.asStateFlow()

    init {
        loadSavedCredentials()
        observeWatchConnection()
        observeWatchVersion()
        observeDebugMode()
        checkConfigSync()
    }

    fun loadSavedCredentials() {
        viewModelScope.launch {
            val saved = credentialStore.credentials.first()
            if (saved != null) {
                _uiState.update {
                    it.copy(
                        serverUrl = saved.serverUrl,
                        username = saved.username,
                        password = "",
                        hasStoredPassword = saved.password.isNotBlank(),
                        hasStoredServerUrl = saved.serverUrl.isNotBlank(),
                        passwordModifiedThisSession = false
                    )
                }
            }
            val local = credentialStore.localConfig.first()
            if (local != null) {
                _uiState.update {
                    it.copy(
                        configServerUrl = local.serverUrl,
                        configUsername = local.username,
                        configPassword = "",
                        configApiToken = local.apiToken,
                        configUseApiToken = local.hasApiToken,
                        configHasStoredPassword = local.password.isNotBlank(),
                        configHasStoredApiToken = local.hasApiToken,
                        configPasswordModifiedThisSession = false
                    )
                }
            }
            // Load user key and Google TTS API key
            val userKey = credentialStore.currentUserKey
            val hasGoogleTtsKey = credentialStore.hasGoogleTtsApiKey
            _uiState.update {
                it.copy(
                    userKey = userKey,
                    deviceName = credentialStore.deviceName,
                    hasStoredGoogleTtsApiKey = hasGoogleTtsKey,
                    debugMode = credentialStore.isDebugMode,
                    watchUseLocalServer = credentialStore.isWatchUseLocalServer,
                    hasUnsavedChanges = false
                )
            }
        }
    }

    private fun observeWatchConnection() {
        viewModelScope.launch {
            dataLayerSender.watchConnectionState.collect { info ->
                _uiState.update { state ->
                    val newStatus = when {
                        info == null -> WatchStatus.NotFound
                        !info.watchAppInstalled -> WatchStatus.AppNotInstalled
                        state.watchStatus == WatchStatus.Synced -> WatchStatus.Synced
                        else -> WatchStatus.Connected
                    }
                    // watchVersionMismatch is derived in observeWatchVersion()
                    state.copy(
                        watchStatus = newStatus,
                        watchName = info?.displayName,
                        watchNodeId = info?.nodeId,
                        watchNearby = info?.isNearby ?: false
                    )
                }
                // When watch becomes connected, check its version
                if (info != null && info.watchAppInstalled) {
                    loadWatchVersionFromDataItem()
                }
            }
        }
    }

    private fun observeDebugMode() {
        viewModelScope.launch {
            credentialStore.debugModeFlow.collect { enabled ->
                _uiState.update { it.copy(debugMode = enabled) }
            }
        }
    }

    /**
     * Check if the watch's config is out of sync with the phone/server.
     * Compares both configVersion (tile layout) and theme.
     * Skips the check if the watch app is not installed or if we just synced successfully.
     */
    fun checkConfigSync() {
        viewModelScope.launch {
            // Don't check sync if the watch app isn't installed — there's nothing to sync with
            if (_uiState.value.watchStatus == WatchStatus.AppNotInstalled) {
                _uiState.update { it.copy(configOutOfSync = false) }
                return@launch
            }

            try {
                val watchStatus = watchStatusReader.readStatus()
                val watchVersion = watchStatus?.configTimestamp?.toIntOrNull()
                val watchTheme = watchStatus?.theme
                AppLog.d("SetupVM", "Sync check: watchVersion=$watchVersion, watchTheme=$watchTheme")

                if (watchVersion == null) {
                    // Watch hasn't synced yet — show as out of sync
                    _uiState.update { it.copy(configOutOfSync = computeConfigOutOfSync(null, null)) }
                    return@launch
                }

                // Theme sync is handled by DataItem listener (PhoneWearListenerService),
                // not by the periodic sync check.

                // Fetch server's configVersion from main page
                val creds = credentialStore.credentials.first() ?: return@launch
                val local = credentialStore.localConfig.first()
                // Never mix credentials: a Config Server uses only its own auth
                // (Bearer > Basic > none); otherwise the Main Server's Basic credentials.
                val (serverUrl, authHeader) = if (local != null && local.isConfigured) {
                    local.serverUrl to local.resolveAuthHeader()
                } else {
                    creds.serverUrl to if (creds.username.isNotBlank() && creds.password.isNotBlank())
                        Credentials.basic(creds.username, creds.password) else null
                }
                val serverVersion = connectionTester.fetchConfigVersion(
                    serverUrl, authHeader, credentialStore.tileNamespace
                )
                AppLog.d("SetupVM", "Sync check: serverVersion=$serverVersion")

                val outOfSync = computeConfigOutOfSync(watchVersion, serverVersion)
                AppLog.d("SetupVM", "Sync check: outOfSync=$outOfSync (configVersion: watch=$watchVersion server=$serverVersion)")
                _uiState.update { it.copy(configOutOfSync = outOfSync) }
            } catch (e: Exception) {
                AppLog.w("SetupVM", "Config sync check failed", e)
                // Unknown is not "out of sync": don't keep a hint from an earlier check
                _uiState.update { it.copy(configOutOfSync = false) }
            }
        }
    }

    // ─── Version Compatibility Check ───

    /**
     * Loads the watch app version from the DataItem (written by the watch on startup).
     * Falls back to a one-shot message request if the DataItem doesn't contain a version yet.
     * Skipped entirely for dev builds (version mismatch never blocks in dev).
     */
    private fun loadWatchVersionFromDataItem() {
        val phoneVersionName = org.openhab.habdroid.wear.phone.BuildConfig.VERSION_NAME
        if (VersionCompat.isDevBuild(phoneVersionName)) {
            return
        }

        viewModelScope.launch {
            // The live message response is authoritative: the watch replies with its actual
            // running BuildConfig version. The persisted DataItem can lag behind (e.g. right
            // after an update, or if a phone read-modify-write re-published a stale appVersion),
            // so only use it to seed a value when we have nothing yet — never to overwrite a
            // version already confirmed live this session.
            if (WatchVersionHolder.watchVersion.value == null) {
                val dataItemVersion = watchStatusReader.readStatus()?.appVersion
                if (!dataItemVersion.isNullOrBlank()) {
                    WatchVersionHolder.update(dataItemVersion)
                    AppLog.d("SetupVM", "Watch version seeded from DataItem: $dataItemVersion")
                }
            }

            // Always request the live version; PhoneWearListenerService updates the holder
            // with the authoritative value when the watch responds.
            dataLayerSender.requestWatchVersion()
                .onFailure { e ->
                    AppLog.w("SetupVM", "Failed to request watch version: ${e.message}")
                }
        }
    }

    /**
     * @deprecated Use [loadWatchVersionFromDataItem] instead. Kept for external callers.
     */
    fun checkWatchVersion() {
        loadWatchVersionFromDataItem()
    }

    /**
     * Derives the version mismatch from the current connection state and the last reported
     * watch version, so it is re-evaluated on every connection change even when the watch
     * reports an unchanged version (StateFlow skips equal values).
     * No-op for dev builds (never blocks).
     */
    private fun observeWatchVersion() {
        val phoneVersionName = org.openhab.habdroid.wear.phone.BuildConfig.VERSION_NAME
        if (VersionCompat.isDevBuild(phoneVersionName)) return

        viewModelScope.launch {
            combine(dataLayerSender.watchConnectionState, WatchVersionHolder.watchVersion) { info, watchVersionName ->
                val connected = info != null && info.watchAppInstalled
                watchVersionName to computeWatchVersionMismatch(connected, watchVersionName, phoneVersionName)
            }.collect { (watchVersionName, blocked) ->
                AppLog.d("SetupVM", "Version check: phone=$phoneVersionName, watch=$watchVersionName, blocked=$blocked")
                _uiState.update {
                    it.copy(
                        watchVersionName = watchVersionName ?: it.watchVersionName,
                        watchVersionMismatch = blocked
                    )
                }
            }
        }
    }

    // ─── Main (Remote) Connection ───

    fun onServerUrlChanged(url: String) {
        _uiState.update { it.copy(serverUrl = url, connectionStatus = ConnectionStatus.Idle, hasUnsavedChanges = true) }
    }

    fun onUsernameChanged(username: String) {
        _uiState.update { it.copy(username = username, connectionStatus = ConnectionStatus.Idle, hasUnsavedChanges = true) }
    }

    fun onPasswordChanged(password: String) {
        _uiState.update {
            it.copy(password = password, connectionStatus = ConnectionStatus.Idle, passwordModifiedThisSession = true, hasUnsavedChanges = true)
        }
    }

    fun testConnection() {
        val state = _uiState.value
        if (state.serverUrl.isBlank()) return

        _uiState.update { it.copy(connectionStatus = ConnectionStatus.Testing, errorMessage = null) }

        viewModelScope.launch {
            val effectivePassword = getEffectivePassword()
            connectionTester.testConnection(
                serverUrl = state.serverUrl.trim(),
                username = state.username.trim(),
                password = effectivePassword
            ).onSuccess {
                _uiState.update { it.copy(connectionStatus = ConnectionStatus.Success) }
            }.onFailure { error ->
                val message = when (error) {
                    is InvalidCredentialsException -> "Invalid username or password"
                    else -> error.message ?: "Connection failed"
                }
                _uiState.update { it.copy(connectionStatus = ConnectionStatus.Failed, errorMessage = message) }
            }
        }
    }

    // ─── User Key (Multi-user namespace) ───

    fun onUserKeyChanged(key: String) {
        // Validate: only allow [a-z0-9_-]
        val sanitized = key.lowercase().filter { it.isLetterOrDigit() || it == '_' || it == '-' }
        _uiState.update { it.copy(userKey = sanitized, hasUnsavedChanges = true) }
    }

    fun onDeviceNameChanged(name: String) {
        _uiState.update { it.copy(deviceName = name, hasUnsavedChanges = true) }
    }

    // ─── Config (Local) Connection ───

    fun onConfigServerUrlChanged(url: String) {
        _uiState.update { it.copy(configServerUrl = url, configConnectionStatus = ConnectionStatus.Idle, hasUnsavedChanges = true) }
    }

    fun onConfigUsernameChanged(username: String) {
        _uiState.update { it.copy(configUsername = username, configConnectionStatus = ConnectionStatus.Idle, hasUnsavedChanges = true) }
    }

    fun onConfigPasswordChanged(password: String) {
        _uiState.update {
            it.copy(configPassword = password, configConnectionStatus = ConnectionStatus.Idle, configPasswordModifiedThisSession = true, hasUnsavedChanges = true)
        }
    }

    fun onConfigApiTokenChanged(token: String) {
        _uiState.update { it.copy(configApiToken = token, configConnectionStatus = ConnectionStatus.Idle, hasUnsavedChanges = true) }
    }

    fun onConfigAuthModeChanged(useApiToken: Boolean) {
        _uiState.update { it.copy(configUseApiToken = useApiToken, configConnectionStatus = ConnectionStatus.Idle, hasUnsavedChanges = true) }
    }

    // ─── Other — Google Cloud TTS ───

    fun onGoogleTtsApiKeyChanged(key: String) {
        _uiState.update {
            it.copy(
                googleTtsApiKey = key,
                googleTtsApiKeyModifiedThisSession = true,
                googleTtsTestStatus = ConnectionStatus.Idle,
                hasUnsavedChanges = true
            )
        }
    }

    fun testGoogleTts() {
        val state = _uiState.value
        val key = if (state.googleTtsApiKeyModifiedThisSession) state.googleTtsApiKey.trim()
        else credentialStore.getGoogleTtsApiKey()

        if (key.isBlank()) return

        _uiState.update { it.copy(googleTtsTestStatus = ConnectionStatus.Testing, googleTtsTestError = null) }

        viewModelScope.launch {
            connectionTester.testGoogleTts(key)
                .onSuccess {
                    _uiState.update { it.copy(googleTtsTestStatus = ConnectionStatus.Success) }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            googleTtsTestStatus = ConnectionStatus.Failed,
                            googleTtsTestError = error.message ?: "TTS test failed"
                        )
                    }
                }
        }
    }

    fun testConfigConnection() {
        val state = _uiState.value
        if (state.configServerUrl.isBlank()) return

        _uiState.update { it.copy(configConnectionStatus = ConnectionStatus.Testing, configErrorMessage = null) }

        viewModelScope.launch {
            val effectivePassword = getEffectiveConfigPassword()
            connectionTester.testConfigConnection(
                serverUrl = state.configServerUrl.trim(),
                username = state.configUsername.trim(),
                password = effectivePassword,
                apiToken = state.configApiToken.trim(),
                namespace = credentialStore.tileNamespace
            ).onSuccess {
                _uiState.update { it.copy(configConnectionStatus = ConnectionStatus.Success) }
            }.onFailure { error ->
                val message = when (error) {
                    is InvalidCredentialsException -> "Invalid username or password"
                    is WriteNotAllowedException -> "Write access denied — enable Basic Auth in Settings > API Security"
                    else -> error.message ?: "Connection failed"
                }
                _uiState.update { it.copy(configConnectionStatus = ConnectionStatus.Failed, configErrorMessage = message) }
            }
        }
    }

    // ─── Watch Local Server Toggle ───

    fun setWatchUseLocalServer(enabled: Boolean) {
        _uiState.update { it.copy(watchUseLocalServer = enabled, hasUnsavedChanges = true) }
        viewModelScope.launch {
            credentialStore.setWatchUseLocalServer(enabled)
        }
    }

    // ─── Save All ───

    fun saveAll() {
        viewModelScope.launch { performSave() }
    }

    /**
     * Tests the configured connections and, if they all pass, writes the settings to the store.
     * Suspends until the outcome is known so callers (e.g. [sendToWatch]) can act on the stored values.
     *
     * @param autoPush push the saved connection to the watch silently after the store write
     */
    private suspend fun performSave(autoPush: Boolean = true): SaveOutcome {
        val state = _uiState.value
        _uiState.update { it.copy(saveStatus = SaveStatus.Testing) }

        return try {
            val errors = mutableListOf<String>()

            // Test main server connection if credentials are configured
            val effectivePassword = getEffectivePassword()
            if (state.serverUrl.isNotBlank()) {
                connectionTester.testConnection(
                    serverUrl = state.serverUrl.trim(),
                    username = state.username.trim(),
                    password = effectivePassword
                ).onSuccess {
                    _uiState.update { it.copy(connectionStatus = ConnectionStatus.Success, errorMessage = null) }
                }.onFailure { error ->
                    val message = when (error) {
                        is InvalidCredentialsException -> "Main Server: Invalid username or password"
                        else -> "Main Server: ${error.message ?: "Connection failed"}"
                    }
                    errors.add(message)
                    _uiState.update { it.copy(connectionStatus = ConnectionStatus.Failed, errorMessage = message) }
                }
            }

            // Test config server connection if configured
            val effectiveConfigPassword = getEffectiveConfigPassword()
            if (state.configServerUrl.isNotBlank()) {
                connectionTester.testConfigConnection(
                    serverUrl = state.configServerUrl.trim(),
                    username = state.configUsername.trim(),
                    password = effectiveConfigPassword,
                    apiToken = state.configApiToken.trim(),
                    namespace = credentialStore.tileNamespace
                ).onSuccess {
                    _uiState.update { it.copy(configConnectionStatus = ConnectionStatus.Success, configErrorMessage = null) }
                }.onFailure { error ->
                    val message = when (error) {
                        is InvalidCredentialsException -> "Config Server: Invalid username or password"
                        is WriteNotAllowedException -> "Config Server: Write access denied"
                        else -> "Config Server: ${error.message ?: "Connection failed"}"
                    }
                    errors.add(message)
                    _uiState.update { it.copy(configConnectionStatus = ConnectionStatus.Failed, configErrorMessage = message) }
                }
            }

            // Test Google TTS API key if configured
            val googleTtsKey = if (state.googleTtsApiKeyModifiedThisSession) state.googleTtsApiKey.trim()
            else credentialStore.getGoogleTtsApiKey()
            if (googleTtsKey.isNotBlank()) {
                connectionTester.testGoogleTts(googleTtsKey)
                    .onSuccess {
                        _uiState.update { it.copy(googleTtsTestStatus = ConnectionStatus.Success, googleTtsTestError = null) }
                    }
                    .onFailure { error ->
                        errors.add("Google TTS: ${error.message ?: "Test failed"}")
                        _uiState.update { it.copy(googleTtsTestStatus = ConnectionStatus.Failed, googleTtsTestError = error.message) }
                    }
            }

            // If any test failed, show warning and stop
            if (errors.isNotEmpty()) {
                _uiState.update { it.copy(saveStatus = SaveStatus.Warning(errors)) }
                return SaveOutcome.NeedsConfirmation(errors)
            }

            // All tests passed (or nothing to test) — proceed with saving
            writeSettings(state, effectivePassword, effectiveConfigPassword, autoPush)
            SaveOutcome.Saved
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w("SetupVM", "Save failed: ${e.message}")
            _uiState.update { it.copy(saveStatus = SaveStatus.Idle) }
            SaveOutcome.Failed(e.message ?: "Save failed")
        }
    }

    /**
     * Force-save even when there are connection warnings.
     * Called from the UI when the user dismisses the warning and chooses to save anyway.
     * If a Save & Sync was waiting on this confirmation, the sync continues after the save.
     */
    fun forceSave() {
        // Ignore a second tap while the first force-save is still writing
        if (_uiState.value.saveStatus == SaveStatus.Saving) return
        val state = _uiState.value
        val syncAfterSave = pendingSyncAfterSave
        pendingSyncAfterSave = false
        _uiState.update { it.copy(saveStatus = SaveStatus.Saving) }
        viewModelScope.launch {
            try {
                val effectivePassword = getEffectivePassword()
                val effectiveConfigPassword = getEffectiveConfigPassword()
                writeSettings(state, effectivePassword, effectiveConfigPassword, autoPush = !syncAfterSave)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w("SetupVM", "Force save failed: ${e.message}")
                _uiState.update {
                    it.copy(
                        saveStatus = SaveStatus.Idle,
                        syncResult = if (syncAfterSave) SyncResult.Error(e.message ?: "Save failed") else it.syncResult
                    )
                }
                return@launch
            }
            if (syncAfterSave) pushToWatchAndReload(state)
        }
    }

    fun dismissSaveWarning() {
        // Cancelling the warning also cancels a Save & Sync that was waiting on it
        if (pendingSyncAfterSave) {
            pendingSyncAfterSave = false
            _uiState.update { it.copy(syncResult = null) }
        }
        _uiState.update { it.copy(saveStatus = SaveStatus.Idle) }
    }

    private suspend fun writeSettings(
        state: SetupUiState,
        effectivePassword: String,
        effectiveConfigPassword: String,
        autoPush: Boolean
    ) {
        _uiState.update { it.copy(saveStatus = SaveStatus.Saving) }

        // Save user key
        credentialStore.saveUserKey(state.userKey)

        // Save device name
        credentialStore.saveDeviceName(state.deviceName)

        // Save main server credentials
        if (state.serverUrl.isNotBlank()) {
            credentialStore.saveCredentials(
                ServerCredentials(
                    serverUrl = state.serverUrl.trim(),
                    username = state.username.trim(),
                    password = effectivePassword,
                    userKey = state.userKey
                )
            )
        }

        // Save config server credentials
        if (state.configServerUrl.isNotBlank()) {
            credentialStore.saveLocalConfig(
                LocalServerConfig(
                    serverUrl = state.configServerUrl.trim(),
                    username = state.configUsername.trim(),
                    password = effectiveConfigPassword,
                    apiToken = state.configApiToken.trim()
                )
            )
        }

        // Save Google Cloud TTS API key
        if (state.googleTtsApiKeyModifiedThisSession) {
            credentialStore.saveGoogleTtsApiKey(state.googleTtsApiKey.trim())
        }

        _uiState.update {
            it.copy(
                hasUnsavedChanges = false,
                hasStoredPassword = effectivePassword.isNotBlank(),
                hasStoredServerUrl = it.hasStoredServerUrl || state.serverUrl.isNotBlank(),
                configHasStoredPassword = effectiveConfigPassword.isNotBlank(),
                configHasStoredApiToken = state.configApiToken.trim().isNotBlank(),
                hasStoredGoogleTtsApiKey = credentialStore.hasGoogleTtsApiKey,
                saveStatus = SaveStatus.Success
            )
        }
        AppLog.d("SetupVM", "All settings saved")

        // Auto-sync credentials to watch if connected
        if (autoPush) syncCredentialsToWatch(state)

        // Reset save status after a short delay
        viewModelScope.launch {
            kotlinx.coroutines.delay(2000)
            _uiState.update { if (it.saveStatus == SaveStatus.Success) it.copy(saveStatus = SaveStatus.Idle) else it }
        }
    }

    /**
     * Pushes connection config to the watch silently after saving.
     * Non-blocking — if watch is not connected, this is a no-op.
     */
    private suspend fun syncCredentialsToWatch(state: SetupUiState) {
        try {
            val node = dataLayerSender.getConnectedWatch() ?: return
            val payload = buildConnectionPayload(state)
            dataLayerSender.sendConnection(payload)
                .onSuccess {
                    AppLog.d("SetupVM", "Connection auto-synced to watch on save")
                }
                .onFailure { e ->
                    AppLog.w("SetupVM", "Auto-sync to watch failed: ${e.message}")
                }
        } catch (e: Exception) {
            AppLog.w("SetupVM", "Auto-sync to watch failed: ${e.message}")
        }
    }

    // ─── Watch Sync ───

    fun sendToWatch() {
        val state = _uiState.value
        _uiState.update { it.copy(syncResult = SyncResult.Sending) }

        viewModelScope.launch {
            // Ensure settings are stored before building the payload from the store
            if (state.hasUnsavedChanges) {
                when (val outcome = performSave(autoPush = false)) {
                    SaveOutcome.Saved -> Unit
                    is SaveOutcome.NeedsConfirmation -> {
                        // Warning dialog is showing; forceSave() continues the sync, dismissSaveWarning() cancels it
                        pendingSyncAfterSave = true
                        return@launch
                    }
                    is SaveOutcome.Failed -> {
                        _uiState.update { it.copy(syncResult = SyncResult.Error(outcome.message)) }
                        return@launch
                    }
                }
            }
            pushToWatchAndReload(state)
        }
    }

    private suspend fun pushToWatchAndReload(state: SetupUiState) {
        // Same gate as Home's Sync to Watch: an incompatible watch app must not receive a sync.
        if (_uiState.value.watchVersionMismatch) {
            _uiState.update { it.copy(syncResult = SyncResult.Error(VERSION_MISMATCH_SYNC_MESSAGE)) }
            return
        }
        val payload = buildConnectionPayload(state, triggerReload = true)
        dataLayerSender.sendConnection(payload)
            .onSuccess {
                _uiState.update { it.copy(syncResult = SyncResult.Success, watchStatus = WatchStatus.Synced, configOutOfSync = false) }
                // Re-check sync status after giving the watch time to reload config + write DataItem
                kotlinx.coroutines.delay(10_000)
                checkConfigSync()
            }
            .onFailure { error ->
                val message = when (error) {
                    is NoWatchConnectedException -> "No watch connected"
                    is NoNetworkException -> "No network connection"
                    else -> error.message ?: "Failed to send"
                }
                _uiState.update { it.copy(syncResult = SyncResult.Error(message)) }
            }
    }

    fun dismissSyncResult() {
        _uiState.update { it.copy(syncResult = null) }
    }

    /**
     * Build a [ConnectionPayload] from the current Setup UI state.
     */
    private suspend fun buildConnectionPayload(
        state: SetupUiState = _uiState.value,
        triggerReload: Boolean = false
    ): ConnectionPayload {
        val effectivePassword = getEffectivePassword()
        val localConfig = if (credentialStore.isWatchUseLocalServer) {
            credentialStore.localConfig.first()
        } else null

        return ConnectionPayload(
            serverUrl = state.serverUrl.trim(),
            username = state.username.trim(),
            password = effectivePassword,
            userKey = state.userKey,
            localServerUrl = localConfig?.serverUrl ?: "",
            localUsername = localConfig?.username ?: "",
            localPassword = localConfig?.password ?: "",
            localApiToken = localConfig?.apiToken ?: "",
            deviceName = credentialStore.deviceName,
            bindingInstalled = credentialStore.isBindingInstalled,
            googleTtsApiKey = getEffectiveGoogleTtsApiKey(),
            triggerReload = triggerReload
        )
    }

    private suspend fun getEffectivePassword(): String {
        val state = _uiState.value
        return if (state.passwordModifiedThisSession) state.password
        else credentialStore.credentials.first()?.password ?: ""
    }

    private suspend fun getEffectiveConfigPassword(): String {
        val state = _uiState.value
        return if (state.configPasswordModifiedThisSession) state.configPassword
        else credentialStore.localConfig.first()?.password ?: ""
    }

    private fun getEffectiveGoogleTtsApiKey(): String {
        val state = _uiState.value
        return if (state.googleTtsApiKeyModifiedThisSession) state.googleTtsApiKey.trim()
        else credentialStore.getGoogleTtsApiKey()
    }
}

data class SetupUiState(
    val watchNodeId: String? = null,
    // Main (Remote) connection
    val serverUrl: String = "https://myopenhab.org",
    val username: String = "",
    val password: String = "",
    val hasStoredPassword: Boolean = false,
    /** A Main Server URL is saved; servers without Basic auth never have a stored password. */
    val hasStoredServerUrl: Boolean = false,
    val passwordModifiedThisSession: Boolean = false,
    val connectionStatus: ConnectionStatus = ConnectionStatus.Idle,
    val errorMessage: String? = null,
    // User key (namespace for multi-user config)
    val userKey: String = "",
    // Watch device name (stable identifier for audio sink binding)
    val deviceName: String = "",
    // Config (Local) connection
    val configServerUrl: String = "",
    val configUsername: String = "",
    val configPassword: String = "",
    val configApiToken: String = "",
    val configUseApiToken: Boolean = false,
    val configHasStoredPassword: Boolean = false,
    val configHasStoredApiToken: Boolean = false,
    val configPasswordModifiedThisSession: Boolean = false,
    val configConnectionStatus: ConnectionStatus = ConnectionStatus.Idle,
    val configErrorMessage: String? = null,
    // Other — Google Cloud TTS
    val googleTtsApiKey: String = "",
    val hasStoredGoogleTtsApiKey: Boolean = false,
    val googleTtsApiKeyModifiedThisSession: Boolean = false,
    val googleTtsTestStatus: ConnectionStatus = ConnectionStatus.Idle,
    val googleTtsTestError: String? = null,
    // Watch
    val watchStatus: WatchStatus = WatchStatus.Unknown,
    val watchName: String? = null,
    val watchNearby: Boolean = false,
    val syncResult: SyncResult? = null,
    val configOutOfSync: Boolean = false,
    val watchVersionName: String? = null,
    val watchVersionMismatch: Boolean = false,
    // Unsaved changes tracking
    val hasUnsavedChanges: Boolean = false,
    // Watch use local server toggle
    val watchUseLocalServer: Boolean = false,
    // Save flow
    val saveStatus: SaveStatus = SaveStatus.Idle,
    // Debug
    val debugMode: Boolean = false
) {
    val canTest: Boolean get() = serverUrl.isNotBlank() && connectionStatus != ConnectionStatus.Testing
    val canTestConfig: Boolean get() = configServerUrl.isNotBlank() && configConnectionStatus != ConnectionStatus.Testing
    val canSave: Boolean get() = hasUnsavedChanges && saveStatus != SaveStatus.Testing && saveStatus != SaveStatus.Saving
    val canSendToWatch: Boolean get() = sendToWatchBlockedReason == null && syncResult != SyncResult.Sending

    /** Why Sync to Watch is disabled, or null when only a running send (or nothing) blocks it. */
    val sendToWatchBlockedReason: String? get() = when {
        watchStatus == WatchStatus.NotFound || watchStatus == WatchStatus.Unknown -> "Connect a watch"
        watchStatus == WatchStatus.AppNotInstalled -> "Install wearOH on the watch"
        watchVersionMismatch -> "Update the watch app"
        connectionStatus != ConnectionStatus.Success && !hasStoredServerUrl -> "Configure the server"
        else -> null
    }
    val connectionTypeLabel: String? get() = when {
        watchStatus == WatchStatus.NotFound || watchStatus == WatchStatus.Unknown || watchStatus == WatchStatus.AppNotInstalled -> null
        watchNearby -> "Bluetooth"
        else -> "Cloud"
    }
    val passwordPlaceholder: String get() = if (hasStoredPassword && !passwordModifiedThisSession) "••••••••" else ""
    val configPasswordPlaceholder: String get() = if (configHasStoredPassword && !configPasswordModifiedThisSession) "••••••••" else ""
    val googleTtsApiKeyPlaceholder: String get() = if (hasStoredGoogleTtsApiKey && !googleTtsApiKeyModifiedThisSession) "••••••••••••••••" else ""
}

enum class ConnectionStatus { Idle, Testing, Success, Failed }
enum class WatchStatus { Unknown, NotFound, AppNotInstalled, Connected, Synced }

sealed interface SyncResult {
    data object Sending : SyncResult
    data object Success : SyncResult
    data class Error(val message: String) : SyncResult
}

/** Result of [SetupViewModel.performSave]. */
sealed interface SaveOutcome {
    data object Saved : SaveOutcome
    data class NeedsConfirmation(val errors: List<String>) : SaveOutcome
    data class Failed(val message: String) : SaveOutcome
}

sealed interface SaveStatus {
    data object Idle : SaveStatus
    data object Testing : SaveStatus
    data object Saving : SaveStatus
    data object Success : SaveStatus
    data class Warning(val errors: List<String>) : SaveStatus
}
