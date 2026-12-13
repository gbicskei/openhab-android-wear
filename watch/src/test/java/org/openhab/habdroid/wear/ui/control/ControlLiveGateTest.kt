package org.openhab.habdroid.wear.ui.control

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlLiveGateTest {
    @Test
    fun liveOnlyWhenStartedAndNotAmbient() {
        assertTrue(shouldRunLiveUpdates(started = true, ambient = false))
        assertFalse(shouldRunLiveUpdates(started = true, ambient = true))
        assertFalse(shouldRunLiveUpdates(started = false, ambient = false))
        assertFalse(shouldRunLiveUpdates(started = false, ambient = true))
    }
}
