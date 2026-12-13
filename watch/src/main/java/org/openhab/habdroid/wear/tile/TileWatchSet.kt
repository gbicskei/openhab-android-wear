package org.openhab.habdroid.wear.tile

import org.openhab.habdroid.wear.data.model.TileItem

/** Placeholder name of a slot without an item (navigation buttons), see OpenHabRepository. */
internal const val PLACEHOLDER_ITEM_NAME = "unknown"

/**
 * Item names whose state the tile needs for [items] (one page): the displayed item, the command
 * target, the double-tap item and group members. Placeholders of item-less slots (navigation
 * buttons) are left out; they don't exist on the server and only produce a useless SSE topic.
 */
internal fun watchedItemNames(items: List<TileItem>): Set<String> {
    val names = mutableSetOf<String>()
    for (item in items) {
        names.add(item.displayItemName)
        item.commandItemName?.let { names.add(it) }
        item.doubleTapItem?.let { names.add(it) }
        // Include Group members so SSE picks up their state changes
        item.item.members?.forEach { member -> names.add(member.name) }
        item.valueItem?.members?.forEach { member -> names.add(member.name) }
    }
    names.remove(PLACEHOLDER_ITEM_NAME)
    names.remove("")
    return names
}

/**
 * Whether a tile request should start a live session although no enter event arrived: it wasn't
 * our own update, the screen is on, and there is no running session (never started, or ended by a
 * live-window rule such as the 60s idle stop).
 */
internal fun shouldStartImplicitSession(
    ownUpdate: Boolean,
    tileVisible: Boolean,
    sessionExpired: Boolean,
    screenInteractive: Boolean
): Boolean = !ownUpdate && screenInteractive && (!tileVisible || sessionExpired)

/**
 * The label drawn on a slot button, ignoring `hideLabel` (the compositor handles that).
 * - A configured label wins.
 * - A navigation slot without an item or label shows the target page's label (page name if the
 *   page has none), never the [PLACEHOLDER_ITEM_NAME].
 * - Other slots show the item's label or name; an item-less non-navigation slot shows nothing.
 */
internal fun resolveSlotLabel(tileItem: TileItem, pageLabels: Map<String, String>): String? {
    tileItem.label?.let { return it }
    val itemless = tileItem.item.name == PLACEHOLDER_ITEM_NAME || tileItem.item.name.isEmpty()
    if (itemless) {
        val target = tileItem.targetPage ?: return null
        return pageLabels[target]?.takeIf { it.isNotBlank() } ?: target
    }
    return tileItem.effectiveLabel
}
