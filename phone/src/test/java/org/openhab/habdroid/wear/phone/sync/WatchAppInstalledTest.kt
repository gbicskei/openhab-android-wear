package org.openhab.habdroid.wear.phone.sync

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchAppInstalledTest {
    @Test
    fun nodeAdvertisingCapability_isInstalled() {
        assertTrue(isWatchAppInstalled("w1", setOf("w1")))
    }

    @Test
    fun nodeNotAdvertisingCapability_isNotInstalled() {
        assertFalse(isWatchAppInstalled("w1", setOf("other")))
        assertFalse(isWatchAppInstalled("w1", emptySet()))
    }

    @Test
    fun capabilityQueryError_assumesInstalled() {
        assertTrue(isWatchAppInstalled("w1", null))
    }
}
