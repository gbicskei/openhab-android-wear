package org.openhab.habdroid.wear.phone.ui.settings

import org.openhab.habdroid.wear.phone.util.UiText
import org.openhab.habdroid.wear.phone.R
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.Wearable
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import org.openhab.habdroid.wear.phone.sync.PhoneDataLayerSender
import org.openhab.habdroid.wear.phone.util.AppLog
import org.openhab.habdroid.wear.shared.sync.SyncConstants
import javax.inject.Inject

data class AssistantSetupState(
    val isTesting: Boolean = false,
    val isRegistering: Boolean = false,
    val testResult: TestResult? = null,
    val statusMessage: UiText? = null
)

data class TestResult(
    val hasPermission: Boolean,
    val isRegistered: Boolean
)

@HiltViewModel
class AssistantSetupViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dataLayerSender: PhoneDataLayerSender
) : ViewModel() {

    private val _state = MutableStateFlow(AssistantSetupState())
    val state: StateFlow<AssistantSetupState> = _state.asStateFlow()

    private val messageClient by lazy { Wearable.getMessageClient(context) }

    companion object {
        private const val TAG = "AssistantSetupVM"
    }
    private var testJob: Job? = null

    /** Asks the watch to register itself as assistant, then re-checks the status. */
    fun register() {
        if (_state.value.isRegistering) return
        _state.update { it.copy(isRegistering = true, statusMessage = null) }
        viewModelScope.launch {
            try {
                val node = dataLayerSender.getConnectedWatch()
                if (node == null) {
                    _state.update { it.copy(statusMessage = UiText.res(R.string.ws_err_watch_not_connected)) }
                    return@launch
                }
                messageClient.sendMessage(
                    node.id,
                    SyncConstants.PATH_ASSISTANT_REGISTER,
                    ByteArray(0)
                ).await()
                delay(1000L)
                test()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.d(TAG, "Register failed: ${e.message}")
                _state.update { it.copy(statusMessage = UiText.res(R.string.assist_register_failed, e.message ?: "")) }
            } finally {
                _state.update { it.copy(isRegistering = false) }
            }
        }
    }

    /**
     * Query the watch via Data Layer to check if the assistant is properly configured.
     * Works over Bluetooth — no WiFi needed. A check that is already running is not restarted.
     */
    fun test() {
        if (testJob?.isActive == true) return
        _state.update { it.copy(isTesting = true, testResult = null, statusMessage = null) }
        testJob = viewModelScope.launch {
            var listener: MessageClient.OnMessageReceivedListener? = null
            try {
                val node = dataLayerSender.getConnectedWatch()
                if (node == null) {
                    _state.update { it.copy(isTesting = false, statusMessage = UiText.res(R.string.ws_err_watch_not_connected)) }
                    return@launch
                }
                val response = CompletableDeferred<TestResult>()
                listener = MessageClient.OnMessageReceivedListener { event ->
                    if (event.path == SyncConstants.PATH_ASSISTANT_STATUS_RESPONSE) {
                        parseAssistantStatus(String(event.data, Charsets.UTF_8))?.let { response.complete(it) }
                    }
                }
                // Register the listener before sending, so a fast reply is not missed. Registration, send
                // and await share one timeout so a stalled Data Layer call cannot leave isTesting stuck.
                // A failed send throws here and is handled by the catch below.
                val result = withTimeoutOrNull(5000L) {
                    messageClient.addListener(listener).await()
                    messageClient.sendMessage(
                        node.id,
                        SyncConstants.PATH_ASSISTANT_STATUS_REQUEST,
                        ByteArray(0)
                    ).await()
                    response.await()
                }
                if (result != null) {
                    _state.update { it.copy(isTesting = false, testResult = result) }
                } else {
                    _state.update { it.copy(isTesting = false, statusMessage = UiText.res(R.string.assist_no_response)) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.d(TAG, "Test failed: ${e.message}")
                _state.update { it.copy(isTesting = false, statusMessage = UiText.res(R.string.assist_test_failed, e.message ?: "")) }
            } finally {
                listener?.let { messageClient.removeListener(it) }
            }
        }
    }
}

/** Parses the watch response `"<hasPermission>|<isRegistered>"`; null if malformed. */
internal fun parseAssistantStatus(data: String): TestResult? {
    val parts = data.split("|")
    if (parts.size != 2) return null
    return TestResult(
        hasPermission = parts[0].toBoolean(),
        isRegistered = parts[1].toBoolean()
    )
}
