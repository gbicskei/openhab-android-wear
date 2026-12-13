package org.openhab.habdroid.wear.tile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.openhab.habdroid.wear.data.model.Item
import org.openhab.habdroid.wear.data.model.TileItem

class TileWatchSetTest {
    private fun item(name: String, members: List<Item>? = null) = Item(name = name, type = "Switch", members = members)

    @Test
    fun navButtonPlaceholderIsNotWatched() {
        val nav = TileItem(item = item(PLACEHOLDER_ITEM_NAME), action = "page:controls")
        val light = TileItem(item = item("FT_Light1"))
        assertEquals(setOf("FT_Light1"), watchedItemNames(listOf(light, nav)))
    }

    @Test
    fun navButtonWithStateItemWatchesTheStateItem() {
        val nav = TileItem(item = item(PLACEHOLDER_ITEM_NAME), action = "page:x", valueItemName = "WT_Nav")
        assertEquals(setOf("WT_Nav"), watchedItemNames(listOf(nav)))
    }

    @Test
    fun commandDoubleTapAndGroupMembersAreWatched() {
        val group = TileItem(
            item = item("G", members = listOf(item("M1"), item("M2"))),
            commandItemName = "CMD",
            doubleTapItem = "DT"
        )
        assertEquals(setOf("G", "M1", "M2", "CMD", "DT"), watchedItemNames(listOf(group)))
    }

    @Test
    fun implicitSession_startsOnPlatformRequestWithoutSession() {
        // No enter event ever arrived (tileVisible false)
        assertTrue(shouldStartImplicitSession(ownUpdate = false, tileVisible = false, sessionExpired = false, screenInteractive = true))
        // Session ended by the 60s idle rule; a tap/platform request re-arms it
        assertTrue(shouldStartImplicitSession(ownUpdate = false, tileVisible = true, sessionExpired = true, screenInteractive = true))
    }

    @Test
    fun implicitSession_notForOwnUpdatesRunningSessionsOrScreenOff() {
        assertFalse(shouldStartImplicitSession(ownUpdate = true, tileVisible = false, sessionExpired = false, screenInteractive = true))
        assertFalse(shouldStartImplicitSession(ownUpdate = false, tileVisible = true, sessionExpired = false, screenInteractive = true))
        assertFalse(shouldStartImplicitSession(ownUpdate = false, tileVisible = false, sessionExpired = false, screenInteractive = false))
    }

    // --- resolveSlotLabel ---

    @Test
    fun configuredLabelWins() {
        val nav = TileItem(item = item(PLACEHOLDER_ITEM_NAME), action = "page:x", label = "Go")
        assertEquals("Go", resolveSlotLabel(nav, mapOf("x" to "Page X")))
    }

    @Test
    fun navSlotWithoutLabelUsesTargetPageLabel() {
        val nav = TileItem(item = item(PLACEHOLDER_ITEM_NAME), action = "page:controls")
        assertEquals("Controls", resolveSlotLabel(nav, mapOf("controls" to "Controls")))
    }

    @Test
    fun navSlotFallsBackToPageNameAndNeverToPlaceholder() {
        val nav = TileItem(item = item(PLACEHOLDER_ITEM_NAME), action = "page:controls")
        assertEquals("controls", resolveSlotLabel(nav, mapOf("controls" to "")))
        assertEquals("controls", resolveSlotLabel(nav, emptyMap()))
    }

    @Test
    fun itemSlotUsesItemLabelOrName() {
        val labelled = TileItem(item = Item(name = "A", label = "Lamp", type = "Switch"))
        val unlabelled = TileItem(item = Item(name = "B", type = "Switch"))
        assertEquals("Lamp", resolveSlotLabel(labelled, emptyMap()))
        assertEquals("B", resolveSlotLabel(unlabelled, emptyMap()))
    }

    @Test
    fun itemlessNonNavSlotHasNoLabel() {
        assertEquals(null, resolveSlotLabel(TileItem(item = item(PLACEHOLDER_ITEM_NAME)), emptyMap()))
    }
}
