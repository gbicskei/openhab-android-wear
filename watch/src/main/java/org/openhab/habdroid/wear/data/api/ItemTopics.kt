package org.openhab.habdroid.wear.data.api

/**
 * openHAB event topics for item state changes.
 *
 * A plain item reports `openhab/items/{item}/statechanged`. A group's own state change is a
 * `GroupItemStateChangedEvent` on `openhab/items/{group}/{member}/statechanged`, with the group's new
 * state in the payload; subscribing only to the plain topic misses it, so a group button kept
 * showing its old value.
 */
internal object ItemTopics {
    fun stateChanged(item: String) = "openhab/items/$item/statechanged"

    fun groupStateChanged(group: String) = "openhab/items/$group/*/statechanged"

    /** Comma-separated SSE topic filter for [items]; [groups] (a subset) also get the group topic. */
    fun filterFor(items: Set<String>, groups: Set<String>): String =
        items.flatMap { name ->
            if (name in groups) listOf(stateChanged(name), groupStateChanged(name)) else listOf(stateChanged(name))
        }.joinToString(",")

    /**
     * The item whose state changed, or null if [topic] isn't a state change. For a group event this
     * is the group, not the member that caused it.
     */
    fun changedItem(topic: String): String? {
        val parts = topic.split("/")
        if (parts.size < 4 || parts[0] != "openhab" || parts[1] != "items") return null
        return when {
            parts.size == 4 && parts[3] == "statechanged" -> parts[2]
            parts.size == 5 && parts[4] == "statechanged" -> parts[2]
            else -> null
        }
    }
}
