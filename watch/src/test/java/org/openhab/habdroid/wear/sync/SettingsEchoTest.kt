package org.openhab.habdroid.wear.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.openhab.habdroid.wear.shared.sync.WatchSettingsPayload
import org.openhab.habdroid.wear.sync.WatchSettingsDataStore.Companion.IncomingAction

class SettingsEchoTest {
    private val watchId = "watch-node"
    private val phoneId = "phone-node"
    private val base = WatchSettingsPayload(appVersion = "1.9.10", appVersionCode = 42, hasSpeaker = true)

    private fun withRate(rate: Float, p: WatchSettingsPayload = base) = p.copy(speechRate = rate)

    @Test
    fun ownWriteIsRecognisedBySourceNode() {
        assertTrue(WatchSettingsDataStore.isOwnWrite(watchId, watchId))
        assertFalse(WatchSettingsDataStore.isOwnWrite(phoneId, watchId))
        assertFalse(WatchSettingsDataStore.isOwnWrite(null, watchId))
        assertFalse(WatchSettingsDataStore.isOwnWrite(watchId, null))
    }

    @Test
    fun ownEchoIsIgnoredEvenWhenSettingsDifferFromCurrent() {
        // Watch wrote A, then B quickly; the echo of A arrives while current is B.
        val a = withRate(0.8f)
        val b = withRate(1.5f)
        assertEquals(IncomingAction.IGNORE, WatchSettingsDataStore.classifyIncoming(watchId, watchId, a, b))
    }

    @Test
    fun phoneRewritingAnEarlierValueIsApplied_AtoBtoA() {
        val a = withRate(0.8f)
        val b = withRate(1.5f)
        // 1. phone sets A, watch applies A
        assertEquals(IncomingAction.APPLY_SETTINGS, WatchSettingsDataStore.classifyIncoming(phoneId, watchId, a, base))
        // 2. watch sets B (current = B; its own echo is ignored)
        assertEquals(IncomingAction.IGNORE, WatchSettingsDataStore.classifyIncoming(watchId, watchId, b, b))
        // 3. phone sets A again, shortly after: must NOT be dropped
        assertEquals(IncomingAction.APPLY_SETTINGS, WatchSettingsDataStore.classifyIncoming(phoneId, watchId, a, b))
    }

    @Test
    fun phoneWriteWithSameSettingsAndFreshStatusIsIgnored() {
        assertEquals(IncomingAction.IGNORE, WatchSettingsDataStore.classifyIncoming(phoneId, watchId, base, base))
    }

    @Test
    fun phoneWriteWithStaleStatusReassertsWatchStatus() {
        val stale = base.copy(appVersion = "1.9.9", appVersionCode = 41)
        assertEquals(IncomingAction.REASSERT_STATUS, WatchSettingsDataStore.classifyIncoming(phoneId, watchId, stale, base))
        val staleTs = base.copy(configTimestamp = "old")
        assertEquals(
            IncomingAction.REASSERT_STATUS,
            WatchSettingsDataStore.classifyIncoming(phoneId, watchId, staleTs, base.copy(configTimestamp = "new"))
        )
    }

    @Test
    fun unknownLocalNodeIgnoresEverything() {
        // Without the local node id the watch's own echo can't be recognised, so it must never apply
        val a = withRate(0.8f)
        assertEquals(IncomingAction.IGNORE, WatchSettingsDataStore.classifyIncoming(phoneId, null, a, base))
        assertEquals(IncomingAction.IGNORE, WatchSettingsDataStore.classifyIncoming(watchId, null, a, base))
        assertEquals(IncomingAction.IGNORE, WatchSettingsDataStore.classifyIncoming(phoneId, null, base, base))
    }
}
