package org.openhab.habdroid.wear.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.openhab.habdroid.wear.shared.sync.WatchSettingsPayload
import org.openhab.habdroid.wear.shared.sync.WatchSettingsPayload.Companion.SettingsItem

class SettingsItemSelectionTest {
    private val watchItem = SettingsItem("watch", WatchSettingsPayload(theme = "BLUE", writtenAt = 100))
    private val phoneItem = SettingsItem("phone", WatchSettingsPayload(theme = "AMBER", writtenAt = 200))

    @Test
    fun preferredHostWinsEvenIfOlder() {
        assertSame(watchItem, WatchSettingsPayload.selectAuthoritative(listOf(phoneItem, watchItem), "watch"))
        assertSame(phoneItem, WatchSettingsPayload.selectAuthoritative(listOf(watchItem, phoneItem), "phone"))
    }

    @Test
    fun withoutPreferredItemTheNewestWins() {
        // Watch after reinstall: no own item, only the phone's.
        assertSame(phoneItem, WatchSettingsPayload.selectAuthoritative(listOf(phoneItem), "watch"))
        // Phone with unknown watch node: newest of both, whatever the list order.
        assertSame(phoneItem, WatchSettingsPayload.selectAuthoritative(listOf(watchItem, phoneItem), null))
        assertSame(phoneItem, WatchSettingsPayload.selectAuthoritative(listOf(phoneItem, watchItem), null))
    }

    @Test
    fun legacyItemsWithoutMarkerAreDeterministic() {
        val a = SettingsItem("a", WatchSettingsPayload())
        val b = SettingsItem("b", WatchSettingsPayload())
        assertSame(a, WatchSettingsPayload.selectAuthoritative(listOf(a, b), null))
    }

    @Test
    fun noItemsGivesNull() {
        assertNull(WatchSettingsPayload.selectAuthoritative(emptyList(), "watch"))
    }

    @Test
    fun writtenAtIsNotASetting() {
        val a = WatchSettingsPayload(writtenAt = 1)
        val b = a.copy(writtenAt = 2)
        assertTrue(a.settingsEqual(b))
        assertFalse(a == b) // a repeated value is still a different DataItem
        assertEquals(a.toMetadataConfig(), b.toMetadataConfig())
        assertFalse(a.toMetadataConfig().containsKey("writtenAt"))
    }

    @Test
    fun oneFieldUpdateOverLatestWatchStateKeepsOtherFields() {
        val latest = WatchSettingsPayload(readAloudEnabled = true, debugMode = false)
        val next = latest.copy(debugMode = true)
        assertTrue(next.readAloudEnabled)
        assertTrue(next.debugMode)
    }
}
