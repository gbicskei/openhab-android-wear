package org.openhab.habdroid.wear.tile

import androidx.wear.protolayout.expression.VersionBuilders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusDotTest {
    @Test
    fun colourFollowsSseOnly() {
        assertEquals(DOT_GREEN, statusDot(sseConnected = true, busy = false).color)
        assertEquals(DOT_GREEN, statusDot(sseConnected = true, busy = true).color)
        assertEquals(DOT_RED, statusDot(sseConnected = false, busy = false).color)
        assertEquals(DOT_RED, statusDot(sseConnected = false, busy = true).color)
    }

    @Test
    fun blinkingFollowsServerCommunicationOnly() {
        assertTrue(statusDot(sseConnected = false, busy = true).blinking)
        assertTrue(statusDot(sseConnected = true, busy = true).blinking)
        assertFalse(statusDot(sseConnected = true, busy = false).blinking)
    }

    private fun v(major: Int, minor: Int) = VersionBuilders.VersionInfo.Builder().setMajor(major).setMinor(minor).build()

    @Test
    fun animationNeedsRendererSchema1_200() {
        assertFalse(supportsDynamicAnimation(v(1, 0)))
        assertFalse(supportsDynamicAnimation(v(1, 199)))
        assertTrue(supportsDynamicAnimation(v(1, 200)))
        assertTrue(supportsDynamicAnimation(v(1, 400)))
        assertTrue(supportsDynamicAnimation(v(2, 0)))
    }

    @Test
    fun staticFallbackOpacityIsDimmed() {
        assertEquals(DOT_STATIC_BUSY_OPACITY, blinkOpacity(animate = false).value, 0f)
        assertEquals(DOT_STATIC_BUSY_OPACITY, blinkOpacity(animate = true).value, 0f)
        assertTrue(blinkOpacity(animate = true).dynamicValue != null)
    }

    @Test
    fun redrawOnlyWhileLiveAndScreenInteractive() {
        assertTrue(shouldRedrawStatusDot(liveAllowed = true, screenInteractive = true))
        // Tile still flagged visible after the screen went off, or session ended by a safety rule
        assertFalse(shouldRedrawStatusDot(liveAllowed = true, screenInteractive = false))
        assertFalse(shouldRedrawStatusDot(liveAllowed = false, screenInteractive = true))
        assertFalse(shouldRedrawStatusDot(liveAllowed = false, screenInteractive = false))
    }
}
