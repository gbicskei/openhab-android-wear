package org.openhab.habdroid.wear.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TtlCacheTest {
    private var now = 0L
    private val cache = TtlCache<String, Int>(ttlMillis = 30_000, clock = { now })

    @Test
    fun entryIsServedUntilTtlThenExpires() {
        cache.put("a", 1)
        now = 29_999
        assertEquals(1, cache.get("a"))
        now = 30_000
        assertNull(cache.get("a"))
    }

    @Test
    fun removeAndClearDropEntries() {
        cache.put("a", 1)
        cache.put("b", 2)
        cache.remove("a")
        assertNull(cache.get("a"))
        assertEquals(2, cache.get("b"))
        cache.clear()
        assertNull(cache.get("b"))
    }
}
