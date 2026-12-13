package org.openhab.habdroid.wear.data.api

import org.junit.Assert.assertEquals
import org.junit.Test

class PollBackoffTest {
    @Test
    fun backsOffThenStaysAtSixtySeconds() {
        assertEquals(15_000L, PollBackoff.delayMillis(0))
        assertEquals(30_000L, PollBackoff.delayMillis(1))
        assertEquals(60_000L, PollBackoff.delayMillis(2))
        assertEquals(60_000L, PollBackoff.delayMillis(50))
    }
}
