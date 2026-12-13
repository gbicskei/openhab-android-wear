package org.openhab.habdroid.wear.tile

import org.openhab.habdroid.wear.data.model.Item
import org.openhab.habdroid.wear.data.model.TileItem
import org.openhab.habdroid.wear.data.model.WearComplicationConfig

/**
 * Pure tap-routing decisions for tile slots, quick actions (single/double tap) and complications.
 * No Android dependencies: the callers map a [TapTarget] to a Clickable / Intent.
 *
 * Documented behavior: Configuration Schema "Tap action routing (watch-side)",
 * "Double-tap action routing" and Complications "Tap Behavior".
 */
sealed interface TapTarget {
    /** Nothing happens (Contact display-only). */
    data object None : TapTarget

    /** Switch tile page; [confirm] routes through PageNavigationActivity. */
    data class Navigate(val page: String, val confirm: Boolean) : TapTarget

    /** Route through QuickActionActivity (single vs double tap detection). */
    data object QuickAction : TapTarget

    data object Rotary : TapTarget
    data object ColorPicker : TapTarget
    data object RollerShutter : TapTarget
    data object ChoicePicker : TapTarget
    data object ToggleControl : TapTarget
    data object Detail : TapTarget

    /** Open the control activity matching the item type (resolved later via [routeAutoControl]). */
    data object AutoControl : TapTarget

    /** Toggle using the state read at tap time. */
    data class Toggle(val confirm: Boolean) : TapTarget

    /** Send a fixed command. */
    data class Command(val cmd: String, val confirm: Boolean) : TapTarget
}

/**
 * Routing for a tile slot tap. Mirrors the ordered rows of the tile routing table.
 * Liveness (the red/green dot) deliberately plays no part: commands must not wait for a state refresh.
 */
fun routeTileTap(tileItem: TileItem): TapTarget {
    val item = tileItem.item
    return when {
        tileItem.isPageNavigation ->
            TapTarget.Navigate(tileItem.targetPage ?: TileItem.PAGE_MAIN, tileItem.needsConfirmation)
        item.isContact -> TapTarget.None
        tileItem.hasDoubleTap -> TapTarget.QuickAction
        tileItem.isRangeControl -> TapTarget.Rotary
        item.type == "Color" -> TapTarget.ColorPicker
        item.type == "Rollershutter" -> TapTarget.RollerShutter
        item.commandDescription?.commandOptions?.isNotEmpty() == true && !tileItem.isForcedToggle ->
            TapTarget.ChoicePicker
        tileItem.needsConfirmation -> {
            // The dialog shows before executing, so the command is baked in at render time
            val fixed = tileItem.commandValue
            val cmd = when {
                tileItem.isCommand && fixed != null -> fixed
                tileItem.displayItem.isActive -> "OFF"
                else -> "ON"
            }
            TapTarget.Command(cmd, confirm = true)
        }
        tileItem.isCommand && tileItem.commandValue != null ->
            TapTarget.Command(tileItem.commandValue, confirm = false)
        else -> TapTarget.Toggle(confirm = false)
    }
}

/**
 * Single tap in QuickActionActivity.
 *
 * @param action primary action: "toggle", "command" or null (auto)
 * @param isToggleableItem whether the (cached/fetched) item type is Switch, Dimmer, Color, Rollershutter or Group
 * @param isRangeItem whether the item is a range item
 * @param isComplementSlot slot has a complement double tap (no doubleTapItem): with an auto primary the
 *   single tap opens the control and the double tap toggles, matching the phone editor
 */
fun routeQuickActionPrimary(
    action: String?,
    fixedCommand: String?,
    needsConfirmation: Boolean,
    isToggleableItem: Boolean,
    isRangeItem: Boolean,
    isComplementSlot: Boolean = false
): TapTarget = when {
    action == null && isComplementSlot -> TapTarget.AutoControl
    needsConfirmation -> when {
        action == "toggle" -> TapTarget.Toggle(confirm = true)
        action == "command" && fixedCommand != null -> TapTarget.Command(fixedCommand, confirm = true)
        action == null && isToggleableItem && !isRangeItem -> TapTarget.Toggle(confirm = true)
        action == null -> TapTarget.AutoControl
        else -> TapTarget.Toggle(confirm = true)
    }
    action == "toggle" || (action == null && isToggleableItem) -> TapTarget.Toggle(confirm = false)
    action == "command" && fixedCommand != null -> TapTarget.Command(fixedCommand, confirm = false)
    action == null -> TapTarget.AutoControl
    else -> TapTarget.Toggle(confirm = false)
}

/**
 * Double tap in QuickActionActivity.
 *
 * @param action double-tap action: "toggle", "command", "auto" or null (both of the latter are auto)
 */
fun routeQuickActionSecondary(
    action: String?,
    command: String?,
    needsConfirmation: Boolean
): TapTarget {
    val effective = if (action == "auto") null else action
    return when {
        needsConfirmation -> when {
            effective == "command" && command != null -> TapTarget.Command(command, confirm = true)
            effective == "toggle" || effective == "command" -> TapTarget.Toggle(confirm = true)
            else -> TapTarget.AutoControl
        }
        effective == "toggle" -> TapTarget.Toggle(confirm = false)
        effective == "command" && command != null -> TapTarget.Command(command, confirm = false)
        effective == null -> TapTarget.AutoControl
        else -> TapTarget.Toggle(confirm = false)
    }
}

/**
 * Resolves [TapTarget.AutoControl] for a known item.
 *
 * @param requireToggleable when true (item fetched from the server) a non-toggleable item falls back
 *   to [TapTarget.Rotary]; when false (item from the tile cache) it falls back to a toggle.
 * @param tileOrder resolve in the order of [routeTileTap] (range before command options), so the
 *   single tap of a complement slot opens the same control as the slot would without a double tap.
 */
fun routeAutoControl(item: Item, requireToggleable: Boolean, tileOrder: Boolean = false): TapTarget = when {
    tileOrder && item.isRange -> TapTarget.Rotary
    item.type == "Color" -> TapTarget.ColorPicker
    item.type == "Rollershutter" -> TapTarget.RollerShutter
    item.commandDescription?.commandOptions?.isNotEmpty() == true -> TapTarget.ChoicePicker
    item.isRange || item.type == "Dimmer" -> TapTarget.Rotary
    !requireToggleable || item.isToggleable -> TapTarget.Toggle(confirm = false)
    else -> TapTarget.Rotary
}

/** Routing for a complication tap. */
fun routeComplicationTap(item: Item, config: WearComplicationConfig?): TapTarget = when {
    config?.readOnly == true -> TapTarget.Detail
    item.type == "Color" -> TapTarget.ColorPicker
    item.type == "Rollershutter" -> TapTarget.RollerShutter
    item.commandDescription?.commandOptions?.isNotEmpty() == true -> TapTarget.ChoicePicker
    item.isRange || item.type == "Dimmer" -> TapTarget.Rotary
    item.type in listOf("Switch", "Group") -> TapTarget.ToggleControl
    else -> TapTarget.Detail
}

/**
 * Command sent by a toggle: Rollershutter UP at position >= 50 else DOWN;
 * everything else OFF if state is ON or numeric > 0, else ON.
 */
fun toggleCommand(itemType: String?, state: String?): String = when {
    itemType == "Rollershutter" -> if ((state?.toDoubleOrNull() ?: 0.0) >= 50.0) "UP" else "DOWN"
    state == "ON" || state?.toDoubleOrNull()?.let { it > 0 } == true -> "OFF"
    else -> "ON"
}

/**
 * Image resource ID for a tile slot. Keyed by page/slot (not item or target page) so slots that
 * share an item or navigation target each get their own image. Used for both resource
 * registration and layout, so the two cannot drift apart.
 */
fun iconResourceId(tileItem: TileItem): String =
    if (tileItem.isPageNavigation) "icon_nav_${tileItem.page}_${tileItem.slot}"
    else "icon_${tileItem.page}_${tileItem.slot}"

/**
 * Retry schedule for a fixed command or toggle that fails because there is no network yet
 * (cold tile open, Wi-Fi/Bluetooth handover). Delays 1s, 2s, 4s, ...; gives up once the next
 * attempt would start later than [GIVE_UP_AFTER_MS] after the first one.
 */
object CommandRetryPolicy {
    const val GIVE_UP_AFTER_MS = 15_000L
    private const val FIRST_DELAY_MS = 1_000L

    /**
     * @param retryIndex 0 for the first retry
     * @param elapsedMs time since the first attempt started
     * @return delay before the next attempt, or null to give up
     */
    fun delayMillis(retryIndex: Int, elapsedMs: Long): Long? {
        val delay = FIRST_DELAY_MS shl retryIndex.coerceIn(0, 10)
        return if (elapsedMs + delay > GIVE_UP_AFTER_MS) null else delay
    }

    /** Only connectivity failures are retried; HTTP errors (4xx/5xx) are final. */
    fun isRetryable(error: Throwable): Boolean = error is java.io.IOException
}
