package org.openhab.habdroid.wear.data.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A transient failure must not switch the batch state stream off for long (device finding). */
class ItemStatesStreamBackoffTest {
    @Test
    fun unsupportedStatusCodes() {
        assertTrue(ItemStatesStream.isUnsupportedStatus(404))
        assertTrue(ItemStatesStream.isUnsupportedStatus(405))
        assertTrue(ItemStatesStream.isUnsupportedStatus(501))
        for (code in listOf(null, 200, 401, 403, 500, 502, 503)) {
            assertFalse("$code", ItemStatesStream.isUnsupportedStatus(code))
        }
    }

    @Test
    fun transientFailureBacksOffBriefly() {
        assertEquals(ItemStatesStream.RETRY_AFTER_TRANSIENT_MS, ItemStatesStream.backoffFor(unsupported = false))
        assertTrue(ItemStatesStream.backoffFor(unsupported = false) <= 60_000L)
    }

    @Test
    fun unsupportedServerBacksOffLong() {
        assertEquals(ItemStatesStream.RETRY_AFTER_UNSUPPORTED_MS, ItemStatesStream.backoffFor(unsupported = true))
        assertTrue(ItemStatesStream.backoffFor(unsupported = true) > ItemStatesStream.backoffFor(unsupported = false))
    }
}
