package org.openhab.habdroid.wear.ui.control

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.openhab.habdroid.wear.data.model.CommandOption
import org.openhab.habdroid.wear.data.model.StateOption
import org.openhab.habdroid.wear.data.repository.OpenHabRepository
import javax.inject.Inject
import org.openhab.habdroid.wear.R
import org.openhab.habdroid.wear.util.UiText
import org.openhab.habdroid.wear.util.uiText

data class ChoicePickerState(
    val itemName: String = "",
    val label: String = "",
    val options: List<ChoiceOption> = emptyList(),
    val currentValue: String = "",
    val themeColor: Long = ControlStyle.DEFAULT_THEME_COLOR,
    val isSending: Boolean = false,
    val isLoading: Boolean = true,
    val error: UiText? = null,
    /** Set once the command was sent successfully; the screen closes when this becomes true. */
    val isDone: Boolean = false
)

/**
 * A selectable option with command value and display label.
 */
data class ChoiceOption(
    val command: String,
    val label: String
)

/**
 * Loads an item's commandOptions (or stateOptions as fallback) and presents
 * them as a selectable list. Sends the chosen option's command to the server.
 */
@HiltViewModel
class ChoicePickerViewModel @Inject constructor(
    private val repository: OpenHabRepository,
    private val themeStore: org.openhab.habdroid.wear.data.repository.ThemeStore,
    private val complicationRefresher: org.openhab.habdroid.wear.complication.ComplicationRefresher,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val itemName: String = savedStateHandle["item_name"] ?: ""

    private val _state = MutableStateFlow(ChoicePickerState(itemName = itemName))
    val state: StateFlow<ChoicePickerState> = _state.asStateFlow()

    init {
        loadOptions()
        loadTheme()
    }

    private fun loadTheme() {
        viewModelScope.launch {
            val theme = themeStore.getTheme()
            _state.value = _state.value.copy(themeColor = theme.color.toLong() and 0xFFFFFFFFL)
        }
    }

    /**
     * Load the item's command options (or state options as fallback) from the server.
     * Priority: commandDescription.commandOptions > stateDescription.options
     */
    private fun loadOptions() {
        viewModelScope.launch {
            repository.getItem(itemName)
                .onSuccess { item ->
                    val options = buildOptionList(item.commandDescription?.commandOptions, item.stateDescription?.options)
                    _state.value = _state.value.copy(
                        itemName = itemName,
                        label = item.displayLabel,
                        options = options,
                        currentValue = item.state,
                        isLoading = false,
                        error = if (options.isEmpty()) UiText.res(R.string.control_no_options) else null
                    )
                }
                .onFailure { error ->
                    _state.value = _state.value.copy(
                        isLoading = false,
                        error = error.uiText(R.string.control_load_failed)
                    )
                }
        }
    }

    /**
     * Send the selected option's command value. Completion is signalled via [ChoicePickerState.isDone]
     * so the screen only closes after the send returned; on failure the screen stays open with the error.
     */
    fun selectOption(option: ChoiceOption) {
        val current = _state.value
        if (current.isSending) return
        _state.value = current.copy(isSending = true, error = null, currentValue = option.command)
        viewModelScope.launch {
            repository.sendCommand(itemName, option.command)
                .onSuccess {
                    complicationRefresher.requestUpdate()
                    _state.value = _state.value.copy(isSending = false, isDone = true)
                }
                .onFailure { error ->
                    _state.value = _state.value.copy(
                        isSending = false,
                        currentValue = current.currentValue,
                        error = error.uiText(R.string.control_send_failed)
                    )
                }
        }
    }

    /**
     * Build a unified option list from commandOptions (preferred) or stateOptions (fallback).
     */
    private fun buildOptionList(
        commandOptions: List<CommandOption>?,
        stateOptions: List<StateOption>?
    ): List<ChoiceOption> {
        // Prefer commandOptions — these are what can be sent as commands
        if (!commandOptions.isNullOrEmpty()) {
            return commandOptions.map { opt ->
                ChoiceOption(
                    command = opt.command,
                    label = opt.label ?: opt.command
                )
            }
        }
        // Fall back to stateOptions (read-only items may have these)
        if (!stateOptions.isNullOrEmpty()) {
            return stateOptions.map { opt ->
                ChoiceOption(
                    command = opt.value,
                    label = opt.label ?: opt.value
                )
            }
        }
        return emptyList()
    }
}
