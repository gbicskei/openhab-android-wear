package org.openhab.habdroid.wear.data.icon

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class IconDiskCacheTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun cache(max: Long = 1000) = IconDiskCache(tmp.newFolder("icons"), max)
    private fun bytes(n: Int, v: Int = 1) = ByteArray(n) { v.toByte() }

    @Test fun putAndGet() {
        val c = cache()
        c.put("raw", "light_ON", bytes(10, 7))
        assertArrayEquals(bytes(10, 7), c.get("raw", "light_ON"))
    }

    @Test fun missIsNull() = assertNull(cache().get("raw", "nope"))

    @Test fun namespacesAreSeparate() {
        val c = cache()
        c.put("raw", "k", bytes(5, 1))
        assertNull(c.get("comp", "k"))
    }

    @Test fun survivesNewInstanceOnSameDir() {
        val dir = tmp.newFolder("persist")
        IconDiskCache(dir, 1000).put("raw", "k", bytes(5, 3))
        assertNotNull(IconDiskCache(dir, 1000).get("raw", "k"))
    }

    @Test fun evictsLeastRecentlyUsedByMtime() {
        val dir = tmp.newFolder("lru")
        val c = IconDiskCache(dir, 250)
        c.put("raw", "a", bytes(100))
        c.put("raw", "b", bytes(100))
        // make a older than b, then read a so it becomes most recently used
        dir.listFiles()!!.forEach { it.setLastModified(1_000L) }
        c.get("raw", "a") // refreshes a's mtime to now
        c.put("raw", "c", bytes(100)) // total 300 > 250 → evict oldest (b)
        assertNotNull(c.get("raw", "a"))
        assertNull(c.get("raw", "b"))
        assertNotNull(c.get("raw", "c"))
        assertEquals(true, c.sizeBytes() <= 250)
    }

    @Test fun oversizedEntryIsIgnored() {
        val c = cache(50)
        c.put("raw", "big", bytes(100))
        assertNull(c.get("raw", "big"))
    }

    @Test fun clearRemovesEverything() {
        val c = cache()
        c.put("raw", "a", bytes(10))
        c.put("comp", "b", bytes(10))
        c.clear()
        assertNull(c.get("raw", "a"))
        assertNull(c.get("comp", "b"))
        assertEquals(0L, c.sizeBytes())
    }
}
