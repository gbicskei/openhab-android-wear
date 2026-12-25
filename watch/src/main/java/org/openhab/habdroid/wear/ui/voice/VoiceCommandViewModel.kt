package org.openhab.habdroid.wear.ui.voice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.openhab.habdroid.wear.data.repository.OpenHabRepository
import org.openhab.habdroid.wear.data.repository.VoicePreferenceStore
import org.openhab.habdroid.wear.R
import org.openhab.habdroid.wear.util.ServerTtsPlayer
import org.openhab.habdroid.wear.util.TtsManager
import org.openhab.habdroid.wear.util.UiText
import javax.inject.Inject
import org.openhab.habdroid.wear.data.repository.VoiceCommandException
import org.openhab.habdroid.wear.util.uiText

sealed interface VoiceUiState {
    data object Idle : VoiceUiState
    data class Listening(val rmsLevel: Float = 0f, val partialText: String = "") : VoiceUiState
    data object Processing : VoiceUiState
    data class Sending(val command: String) : VoiceUiState
    data class Success(val responseText: UiText, val isSpeaking: Boolean = false, val ttsUsed: Boolean = false) : VoiceUiState
    data class Error(val message: UiText) : VoiceUiState
}

/** Handles voice command flow — sends recognized speech text to the openHAB voice interpreter endpoint. */
@HiltViewModel
class VoiceCommandViewModel @Inject constructor(
    private val repository: OpenHabRepository,
    private val ttsManager: TtsManager,
    private val serverTtsPlayer: ServerTtsPlayer,
    private val voicePreferenceStore: VoicePreferenceStore
) : ViewModel() {

    private val _uiState = MutableStateFlow<VoiceUiState>(VoiceUiState.Idle)
    val uiState: StateFlow<VoiceUiState> = _uiState.asStateFlow()

    fun sendVoiceCommand(text: String) {
        viewModelScope.launch {
            _uiState.value = VoiceUiState.Sending(text)
            repository.sendVoiceCommand(text)
                .onSuccess { responseText ->
                    val displayText = if (responseText.isBlank()) UiText.res(R.string.voice_done) else UiText.Plain(responseText)

                    // Speak the response if TTS is enabled
                    val ttsEnabled = voicePreferenceStore.voiceResponseSpoken.first()
                    if (ttsEnabled) {
                        val useServer = voicePreferenceStore.serverTtsEnabled.first()
                        if (useServer) {
                            val apiKey = voicePreferenceStore.serverTtsApiKey.first()
                            val voice = voicePreferenceStore.serverTtsVoice.first()
                            if (apiKey.isNotBlank()) {
                                _uiState.value = VoiceUiState.Success(responseText = displayText, isSpeaking = true, ttsUsed = true)
                                serverTtsPlayer.setApiKey(apiKey)
                                serverTtsPlayer.speakFromServer(responseText, voice = voice)
                                _uiState.value = VoiceUiState.Success(responseText = displayText, isSpeaking = false, ttsUsed = true)
                            } else {
                                _uiState.value = VoiceUiState.Success(responseText = displayText)
                            }
                        } else {
                            // Local TTS — apply speech rate and pitch from preferences
                            val speechRate = voicePreferenceStore.ttsSpeechRate.first()
                            val pitch = voicePreferenceStore.ttsPitch.first()
                            _uiState.value = VoiceUiState.Success(responseText = displayText, isSpeaking = true, ttsUsed = true)
                            ttsManager.speak(responseText, speechRate = speechRate, pitch = pitch)
                            _uiState.value = VoiceUiState.Success(responseText = displayText, isSpeaking = false, ttsUsed = true)
                        }
                    } else {
                        _uiState.value = VoiceUiState.Success(responseText = displayText)
                    }
                }
                .onFailure { error ->
                    _uiState.value = VoiceUiState.Error(
                        (error as? VoiceCommandException)?.uiText ?: error.uiText(R.string.voice_command_failed)
                    )
                }
        }
    }

    fun setError(message: UiText) {
        _uiState.value = VoiceUiState.Error(message)
    }

    fun setListening() {
        _uiState.value = VoiceUiState.Listening()
    }

    fun setSpeaking() {
        val current = _uiState.value
        if (current is VoiceUiState.Listening) {
            _uiState.value = current.copy(rmsLevel = current.rmsLevel)
        }
    }

    fun setProcessing() {
        _uiState.value = VoiceUiState.Processing
    }

    fun updateRmsLevel(rmsDb: Float) {
        val current = _uiState.value
        if (current is VoiceUiState.Listening) {
            _uiState.value = current.copy(rmsLevel = rmsDb)
        }
    }

    fun setPartialResult(text: String) {
        val current = _uiState.value
        if (current is VoiceUiState.Listening) {
            _uiState.value = current.copy(partialText = text)
        }
    }

    fun reset() {
        _uiState.value = VoiceUiState.Idle
    }

    override fun onCleared() {
        super.onCleared()
        ttsManager.stop()
        serverTtsPlayer.stop()
    }
}
