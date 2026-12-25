package org.openhab.habdroid.wear.complication

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.openhab.habdroid.wear.data.model.Item
import org.openhab.habdroid.wear.data.repository.OpenHabRepository
import javax.inject.Inject
import org.openhab.habdroid.wear.R
import org.openhab.habdroid.wear.util.UiText
import org.openhab.habdroid.wear.util.uiText

/**
 * ViewModel for the complication configuration activity.
 * Fetches items flagged for complications and exposes them for the picker UI.
 */
@HiltViewModel
class ComplicationConfigViewModel @Inject constructor(
    private val repository: OpenHabRepository,
    private val complicationPreferenceStore: ComplicationPreferenceStore,
    val iconResolver: org.openhab.habdroid.wear.data.icon.IconResolver
) : ViewModel() {

    private val _uiState = MutableStateFlow<ComplicationConfigUiState>(ComplicationConfigUiState.Loading)
    val uiState: StateFlow<ComplicationConfigUiState> = _uiState.asStateFlow()

    init {
        loadItems()
    }

    private fun loadItems() {
        viewModelScope.launch {
            _uiState.value = ComplicationConfigUiState.Loading

            val configs = repository.getComplicationConfigs().getOrDefault(emptyList())

            repository.getComplicationItems()
                .onSuccess { items ->
                    if (items.isEmpty()) {
                        _uiState.value = ComplicationConfigUiState.Empty
                    } else {
                        _uiState.value = ComplicationConfigUiState.Success(items, configs)
                    }
                }
                .onFailure { error ->
                    _uiState.value = ComplicationConfigUiState.Error(
                        error.uiText(R.string.complication_load_items_failed)
                    )
                }
        }
    }

    /**
     * Save the selected item for the given complication slot.
     */
    suspend fun selectItem(complicationId: Int, itemName: String) {
        complicationPreferenceStore.setItemForSlot(complicationId, itemName)
    }

    fun retry() {
        loadItems()
    }
}

/**
 * UI state for the complication configuration screen.
 */
sealed interface ComplicationConfigUiState {
    data object Loading : ComplicationConfigUiState
    data class Success(
        val items: List<Item>,
        val configs: List<org.openhab.habdroid.wear.data.model.WearComplicationConfig> = emptyList()
    ) : ComplicationConfigUiState
    data object Empty : ComplicationConfigUiState
    data class Error(val message: UiText) : ComplicationConfigUiState
}
