package org.openhab.habdroid.wear.tile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class CommandRetryPolicyTest {
    @Test fun backoffDoubles() {
        assertEquals(1_000L, CommandRetryPolicy.delayMillis(0, 0))
        assertEquals(2_000L, CommandRetryPolicy.delayMillis(1, 1_000))
        assertEquals(4_000L, CommandRetryPolicy.delayMillis(2, 3_000))
        assertEquals(8_000L, CommandRetryPolicy.delayMillis(3, 7_000))
    }

    @Test fun givesUpAfterFifteenSeconds() {
        assertNull(CommandRetryPolicy.delayMillis(4, 15_000))
        assertNull(CommandRetryPolicy.delayMillis(3, 8_000))
        assertEquals(1_000L, CommandRetryPolicy.delayMillis(0, 14_000))
    }

    @Test fun onlyConnectivityFailuresRetry() {
        assertTrue(CommandRetryPolicy.isRetryable(IOException("no network")))
        assertFalse(CommandRetryPolicy.isRetryable(IllegalStateException("http 404")))
    }
}
