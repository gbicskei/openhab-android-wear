package org.openhab.habdroid.wear.sync

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.openhab.habdroid.wear.shared.sync.WatchSettingsPayload

class RecentPublishedSettingsTest {
    private val base = WatchSettingsPayload(appVersion = "1.9.10")
    private val a = base.copy(speechRate = 1.1f)
    private val ab = a.copy(pitch = 1.2f)

    @Test
    fun staleEchoOfFirstOfTwoQuickWritesIsRecognisedAsOwn() {
        val recent = RecentPublishedSettings()
        recent.record(a, now = 0)
        recent.record(ab, now = 10)
        // Echo of A arrives although current is already AB.
        assertFalse(a.settingsEqual(ab))
        assertTrue(recent.consumeIfPublished(a, now = 20))
        assertTrue(recent.consumeIfPublished(ab, now = 30))
    }

    @Test
    fun echoIsConsumedOnce() {
        val recent = RecentPublishedSettings()
        recent.record(a, now = 0)
        assertTrue(recent.consumeIfPublished(a, now = 1))
        assertFalse(recent.consumeIfPublished(a, now = 2))
    }

    @Test
    fun unknownPayloadAndExpiredEntriesAreNotOwn() {
        val recent = RecentPublishedSettings(ttlMs = 100)
        recent.record(a, now = 0)
        assertFalse(recent.consumeIfPublished(ab, now = 1))
        assertFalse(recent.consumeIfPublished(a, now = 1000))
    }

    @Test
    fun sizeIsBounded() {
        val recent = RecentPublishedSettings(maxSize = 2)
        recent.record(a, now = 0)
        recent.record(ab, now = 1)
        recent.record(base, now = 2)
        assertFalse(recent.consumeIfPublished(a, now = 3))
    }
}
