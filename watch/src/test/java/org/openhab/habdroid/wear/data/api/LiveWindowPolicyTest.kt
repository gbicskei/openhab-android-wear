package org.openhab.habdroid.wear.data.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveWindowPolicyTest {
    private val start = 1_000_000L

    private fun reason(now: Long, lastActivity: Long = start, interactive: Boolean = true) =
        LiveWindowPolicy.stopReason(now, start, lastActivity, interactive)

    @Test
    fun runsWhileActiveAndScreenOn() {
        assertNull(reason(now = start + 30_000))
    }

    @Test
    fun screenOffStopsImmediately() {
        assertEquals(LiveStopReason.SCREEN_OFF, reason(now = start + 1, interactive = false))
    }

    @Test
    fun idleAfter60sWithoutActivity() {
        assertNull(reason(now = start + 59_999))
        assertEquals(LiveStopReason.IDLE, reason(now = start + 60_000))
    }

    @Test
    fun activityExtendsTheWindow() {
        assertNull(reason(now = start + 100_000, lastActivity = start + 90_000))
    }

    @Test
    fun hardMaximumEvenWithActivity() {
        val now = start + LiveWindowPolicy.MAX_SESSION_MS
        assertEquals(LiveStopReason.MAX_SESSION, reason(now = now, lastActivity = now))
    }
}
