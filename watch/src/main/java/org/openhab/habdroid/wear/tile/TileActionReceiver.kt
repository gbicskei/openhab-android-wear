package org.openhab.habdroid.wear.tile

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import org.openhab.habdroid.wear.util.AppLog
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.tiles.TileService
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.openhab.habdroid.wear.data.repository.OpenHabRepository
import org.openhab.habdroid.wear.ui.theme.WearOHTheme
import javax.inject.Inject

/**
 * Transparent activity that handles tile button clicks.
 * If needs_confirmation is true, shows a confirmation dialog first.
 * Otherwise sends the command immediately and finishes.
 */
@AndroidEntryPoint
class TileActionReceiver : ComponentActivity() {

    @Inject
    lateinit var repository: OpenHabRepository

    @Inject
    lateinit var itemCache: org.openhab.habdroid.wear.data.repository.ItemCache

    @Inject
    lateinit var tileStateEventSource: org.openhab.habdroid.wear.data.api.TileStateEventSource

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val itemName = intent.getStringExtra("item_name")
        val needsConfirmation = intent.getBooleanExtra("needs_confirmation", false)
        val label = intent.getStringExtra("label") ?: itemName ?: ""

        if (itemName == null) {
            AppLog.w(TAG, "Tile action received with missing item_name extra")
            finish()
            return
        }

        if (needsConfirmation) {
            // Show confirmation UI
            setContent {
                WearOHTheme {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Are you sure?",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp, bottom = 16.dp)
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Button(
                            onClick = { finish() },
                            label = { Text("No") },
                            icon = { Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(20.dp)) }
                        )
                        Button(
                            onClick = {
                                executeCommand(itemName)
                                finish()
                            },
                            label = { Text("Yes") },
                            icon = { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(20.dp)) }
                        )
                    }
                }
                }
            }
        } else {
            // No confirmation needed — execute immediately
            executeCommand(itemName)
            finish()
        }
    }

    private fun executeCommand(itemName: String) {
        AppLog.d(TAG, "Tile action: sending command to '$itemName'")
        val appContext = applicationContext
        val command = intent.getStringExtra("command")
        CoroutineScope(Dispatchers.IO).launch {
            // Progress shows as the blinking status dot on the tile; only a failure gets a toast
            val sendResult: Result<Unit> = if (command != null) {
                // Fixed command from tile builder: needs no state, so never wait for a refresh
                AppLog.d(TAG, "Sending fixed command: $command")
                sendWithRetry(itemName, command)
            } else {
                sendToggle(itemName)
            }
            if (sendResult.isFailure) showToast(appContext, "Failed")
            if (sendResult.isFailure) return@launch

            // Refresh all states from server (picks up side effects like mutual exclusion in scenes)
            kotlinx.coroutines.delay(500) // brief delay for server rule to finish
            // Only the visible page's items (the tile's watched set); all items if none is known yet
            repository.refreshStates(tileStateEventSource.watchedItems.ifEmpty { null })

            // Request tile refresh
            TileService.getUpdater(appContext)
                .requestUpdate(OpenHabTileService::class.java)
        }
    }

    /**
     * Toggle: when the cached state predates the last tile enter (stale), fetch the current state
     * first with a short timeout and fall back to the cache if that fails or times out.
     */
    private suspend fun sendToggle(itemName: String): Result<Unit> {
        val cachedState = repository.getCachedItemState(itemName)
        val state = if (cachedState != null && itemCache.statesLoaded) {
            cachedState
        } else {
            val fetched = withTimeoutOrNull(TOGGLE_FETCH_TIMEOUT_MS) { repository.getItem(itemName).getOrNull() }
            fetched?.state ?: cachedState
        }
        val toggleCommand = when {
            state != null -> toggleCommandFor(state)
            else -> {
                AppLog.w(TAG, "No state for '$itemName' (cache and fetch failed), using fallback: ON")
                "ON"
            }
        }
        AppLog.d(TAG, "Toggle state: $state, sending: $toggleCommand")
        return sendWithRetry(itemName, toggleCommand)
    }

    private fun toggleCommandFor(state: String): String =
        if (state == "ON" || state.toDoubleOrNull()?.let { it > 0 } == true) "OFF" else "ON"

    /** Sends [command]; connectivity failures are retried per [CommandRetryPolicy]. */
    private suspend fun sendWithRetry(itemName: String, command: String): Result<Unit> {
        val start = SystemClock.elapsedRealtime()
        var retry = 0
        while (true) {
            val result = repository.sendCommand(itemName, command)
            if (result.isSuccess) {
                itemCache.updateItemState(itemName, normalizeStateForCache(itemName, command))
                return result
            }
            val error = result.exceptionOrNull()
            val delayMs = if (error != null && CommandRetryPolicy.isRetryable(error)) {
                CommandRetryPolicy.delayMillis(retry, SystemClock.elapsedRealtime() - start)
            } else null
            if (delayMs == null) {
                AppLog.w(TAG, "Command to '$itemName' failed after $retry retries", error)
                return result
            }
            AppLog.d(TAG, "Command to '$itemName' failed (${error?.message}), retry ${retry + 1} in ${delayMs}ms")
            kotlinx.coroutines.delay(delayMs)
            retry++
        }
    }

    private fun showToast(context: Context, text: String) {
        Handler(Looper.getMainLooper()).post { Toast.makeText(context, text, Toast.LENGTH_SHORT).show() }
    }

    /**
     * Normalizes ON/OFF commands to numeric equivalents for Dimmer items so the
     * optimistic cache update displays a consistent value (e.g. "100" instead of "ON").
     * openHAB always reports Dimmer state as a number, but the toggle sends ON/OFF commands.
     */
    private fun normalizeStateForCache(itemName: String, command: String): String {
        if (command != "ON" && command != "OFF") return command
        val tileItem = itemCache.get()?.find { it.item.name == itemName || it.commandTargetName == itemName }
        val itemType = tileItem?.item?.type ?: return command
        return when {
            itemType == "Dimmer" || (itemType.startsWith("Group") && tileItem.item.groupType == "Dimmer") -> {
                if (command == "ON") "100" else "0"
            }
            itemType == "Color" || (itemType.startsWith("Group") && tileItem.item.groupType == "Color") -> {
                // Color state is H,S,B — can't meaningfully represent ON/OFF as HSB,
                // so keep the command as-is; server will report real state shortly
                command
            }
            else -> command
        }
    }

    companion object {
        private const val TAG = "TileActionReceiver"
        private const val TOGGLE_FETCH_TIMEOUT_MS = 3_000L
    }
}
