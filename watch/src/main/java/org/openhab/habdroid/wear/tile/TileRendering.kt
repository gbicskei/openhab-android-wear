package org.openhab.habdroid.wear.tile

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.openhab.habdroid.wear.data.icon.IconState
import java.security.MessageDigest

/** Everything that determines how one slot's icon image looks. */
data class SlotRender(
    val resourceId: String,
    val iconRef: String,
    /** Item state; only used by openHAB classic icons, which vary by state */
    val state: String,
    val iconState: IconState,
    val label: String?,
    val stateText: String?,
    val hideLabel: Boolean = false
)

/**
 * Derives the tile resource version from what the icons depend on, so a re-render that changes
 * nothing visible lets the renderer skip the resources request.
 */
object TileResourceVersion {
    fun compute(slots: List<SlotRender>, themeColor: Int, statesLoaded: Boolean, retryNonce: Int): String {
        val text = buildString {
            append(themeColor).append('|').append(statesLoaded).append('|').append(retryNonce)
            for (slot in slots) {
                append('\n').append(slot.resourceId)
                append('|').append(slot.iconRef)
                append('|').append(if (dependsOnState(slot.iconRef)) slot.state else "")
                append('|').append(slot.iconState.name)
                append('|').append(slot.label ?: "\u0000")
                append('|').append(slot.hideLabel)
                append('|').append(slot.stateText ?: "\u0000")
            }
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    /** openHAB classic icons are requested with the item state; Iconify/Material icons are not. */
    private fun dependsOnState(iconRef: String) =
        !iconRef.startsWith("iconify:") && !iconRef.startsWith("material:")
}

/**
 * Runs [action] at most once per [minIntervalMs]. Calls inside the window collapse into one
 * trailing run at the end of the window, so the latest change is never lost.
 */
class UpdateCoalescer(
    private val scope: CoroutineScope,
    private val minIntervalMs: Long,
    private val now: () -> Long,
    private val action: () -> Unit
) {
    private var lastRun = Long.MIN_VALUE / 2
    private var pending: Job? = null

    @Synchronized
    fun request() {
        if (pending?.isActive == true) return
        val wait = lastRun + minIntervalMs - now()
        if (wait <= 0) {
            run()
        } else {
            pending = scope.launch {
                delay(wait)
                synchronized(this@UpdateCoalescer) { run() }
            }
        }
    }

    @Synchronized
    fun cancel() {
        pending?.cancel()
        pending = null
    }

    private fun run() {
        lastRun = now()
        action()
    }
}
