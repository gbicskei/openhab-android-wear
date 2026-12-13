package org.openhab.habdroid.wear.data.icon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IconFailurePolicyTest {
    @Test
    fun retryDelaysBackOffThenStop() {
        assertEquals(5_000L, IconRetryPolicy.delayMillis(0))
        assertEquals(30_000L, IconRetryPolicy.delayMillis(1))
        assertEquals(120_000L, IconRetryPolicy.delayMillis(2))
        assertNull(IconRetryPolicy.delayMillis(3))
    }

    @Test
    fun notBlockedBeforeFailure() {
        assertFalse(IconNegativeCache { 0L }.isBlocked("a"))
    }

    @Test
    fun http404IsPermanentUntilCleared() {
        var now = 0L
        val cache = IconNegativeCache { now }
        cache.recordFailure("a", 404)
        now = 24 * 3_600_000L
        assertTrue(cache.isBlocked("a"))
        cache.clear()
        assertFalse(cache.isBlocked("a"))
    }

    @Test
    fun networkErrorExpiresAfterTwoMinutes() {
        var now = 1_000L
        val cache = IconNegativeCache { now }
        cache.recordFailure("a", null)
        now += IconNegativeCache.TRANSIENT_TTL_MS - 1
        assertTrue(cache.isBlocked("a"))
        now += 1
        assertFalse(cache.isBlocked("a"))
    }

    @Test
    fun otherHttpErrorsAreTransient() {
        var now = 0L
        val cache = IconNegativeCache { now }
        cache.recordFailure("a", 500)
        now = IconNegativeCache.TRANSIENT_TTL_MS
        assertFalse(cache.isBlocked("a"))
    }
}
