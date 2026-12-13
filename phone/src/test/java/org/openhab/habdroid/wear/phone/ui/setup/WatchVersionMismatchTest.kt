package org.openhab.habdroid.wear.phone.ui.setup

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchVersionMismatchTest {

    private val phone = "1.9.10"

    @Test
    fun incompatibleVersionWhileConnected_isMismatch() {
        assertTrue(computeWatchVersionMismatch(true, "1.8.0", phone))
    }

    @Test
    fun compatibleVersion_isNotMismatch() {
        assertFalse(computeWatchVersionMismatch(true, "1.9.3", phone))
    }

    @Test
    fun disconnected_isNotMismatch() {
        assertFalse(computeWatchVersionMismatch(false, "1.8.0", phone))
    }

    @Test
    fun unknownVersion_isNotMismatch() {
        assertFalse(computeWatchVersionMismatch(true, null, phone))
    }

    @Test
    fun devBuild_neverBlocks() {
        assertFalse(computeWatchVersionMismatch(true, "1.8.0", "1.9.10.dev"))
        assertFalse(computeWatchVersionMismatch(true, "1.8.0.dev", phone))
    }

    @Test
    fun reconnectWithSameVersion_isMismatchAgain() {
        val version = "1.8.0"
        val sequence = listOf(true, false, true).map { computeWatchVersionMismatch(it, version, phone) }
        assertTrue(sequence == listOf(true, false, true))
    }

    @Test
    fun updatingWatchToCompatibleVersion_clearsMismatch() {
        assertTrue(computeWatchVersionMismatch(true, "1.8.0", phone))
        assertFalse(computeWatchVersionMismatch(true, "1.9.0", phone))
    }
}
