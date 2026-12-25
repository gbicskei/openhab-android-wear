package org.openhab.habdroid.wear.ui.control

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconToggleButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.openhab.habdroid.wear.complication.ComplicationRefresher
import org.openhab.habdroid.wear.data.repository.OpenHabRepository
import org.openhab.habdroid.wear.data.repository.ThemeStore
import org.openhab.habdroid.wear.ui.theme.WearOHTheme
import org.openhab.habdroid.wear.util.AppLog
import javax.inject.Inject
import androidx.compose.ui.res.stringResource
import org.openhab.habdroid.wear.R
import org.openhab.habdroid.wear.util.uiText

/**
 * Toggle control activity for Switch items.
 * Shows the wearOH icon, item value using shortText config, and a toggle button.
 */
@AndroidEntryPoint
class ToggleControlActivity : ComponentActivity() {

    @Inject
    lateinit var repository: OpenHabRepository

    @Inject
    lateinit var complicationRefresher: ComplicationRefresher

    @Inject
    lateinit var themeStore: ThemeStore

    private lateinit var liveGate: ControlLiveGate

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        liveGate = ControlLiveGate(this)

        val itemName = intent.getStringExtra("item_name") ?: run {
            finish()
            return
        }
        val label = intent.getStringExtra("label") ?: ""

        setContent {
            WearOHTheme {
                ToggleControlScreen(
                    itemName = itemName,
                    passedLabel = label,
                    repository = repository,
                    themeStore = themeStore,
                    liveActive = liveGate.active,
                    onCommandSent = {
                        complicationRefresher.requestUpdate()
                        finish()
                    }
                )
            }
        }
    }
}

@Composable
private fun ToggleControlScreen(
    itemName: String,
    passedLabel: String,
    repository: OpenHabRepository,
    themeStore: ThemeStore,
    liveActive: StateFlow<Boolean>,
    onCommandSent: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    var title by remember { mutableStateOf("") }
    var valueText by remember { mutableStateOf("") }
    var isOn by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }
    var sendError by remember { mutableStateOf<String?>(null) }
    var isSending by remember { mutableStateOf(false) }
    // Bumped on every live state update; a failed send only rolls back if nothing newer arrived
    var stateRevision by remember { mutableIntStateOf(0) }
    var themeColor by remember { mutableStateOf(ControlStyle.DEFAULT_THEME_COLOR) }

    LaunchedEffect(Unit) {
        themeColor = themeStore.getTheme().color.toLong() and 0xFFFFFFFFL
    }

    LaunchedEffect(itemName) {
        val itemResult = repository.getItem(itemName)

        itemResult.onSuccess { item ->
            isOn = item.state == "ON" || item.state == "OPEN"

            // Use passed label, fall back to item's actual label, then name
            title = passedLabel.takeIf { it.isNotBlank() && it != item.type }
                ?: item.label?.takeIf { it.isNotBlank() }
                ?: item.name

            // Use transformedState (server-formatted via stateDescription)
            valueText = item.transformedState
                ?.takeIf { it !in listOf("NULL", "UNDEF") }
                ?: formatStateDisplay(context, item.state)

            isLoading = false
        }.onFailure {
            isLoading = false
        }
    }

    // Subscribe to SSE events for real-time state updates while visible
    // Only while the activity is STARTED and not ambient (H25 B2)
    LaunchedEffect(itemName) {
        liveActive.collectLatest { active ->
            if (!active) return@collectLatest
            repository.observeItemState(itemName).collect { newState ->
                isOn = newState == "ON" || newState == "OPEN"
                valueText = formatStateDisplay(context, newState)
                stateRevision++
            }
        }
    }

    if (isLoading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Item label
            ControlLabel(text = title)

            // Value text
            ControlValue(
                text = valueText,
                highlighted = isOn,
                highlightColor = Color(themeColor),
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp)
            )

            // Toggle button
            IconToggleButton(
                checked = isOn,
                onCheckedChange = { newState ->
                    if (!isSending) {
                        val previousOn = isOn
                        val previousText = valueText
                        val revisionAtSend = stateRevision
                        isSending = true
                        sendError = null
                        isOn = newState
                        valueText = context.getString(if (newState) R.string.state_on else R.string.state_off)
                        scope.launch {
                            val command = if (newState) "ON" else "OFF"
                            repository.sendCommand(itemName, command)
                                .onSuccess {
                                    AppLog.d("ToggleControl", "Sent $command to $itemName")
                                    onCommandSent()
                                }
                                .onFailure { error ->
                                    // Stay open with the error. Restore the previous state unless a newer
                                    // server state arrived meanwhile (that one is authoritative).
                                    if (stateRevision == revisionAtSend) {
                                        isOn = previousOn
                                        valueText = previousText
                                    }
                                    sendError = error.uiText(R.string.control_send_failed).resolve(context)
                                    isSending = false
                                }
                        }
                    }
                },
                modifier = Modifier.size(52.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PowerSettingsNew,
                    contentDescription = stringResource(if (isOn) R.string.toggle_turn_off else R.string.toggle_turn_on),
                    modifier = Modifier.size(28.dp)
                )
            }

            // Send failure: stay open and show the error
            sendError?.let { message ->
                Text(
                    text = message,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }

        // wearOH logo at top center
        ControlLogo(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = ControlStyle.LogoTopOffset)
        )
    }
}
