package org.openhab.habdroid.wear.data.api

import io.mockk.mockk
import io.mockk.verify
import org.junit.Test

class DefaultNetworkMonitorTest {
    private val selector = mockk<ServerSelector>(relaxed = true)
    private val monitor = DefaultNetworkMonitor(mockk(relaxed = true), selector)

    @Test
    fun firstCallbackAndSameNetworkDoNotReset() {
        monitor.handleAvailable("wifi")
        monitor.handleAvailable("wifi")
        verify(exactly = 0) { selector.reset() }
    }

    @Test
    fun realDefaultNetworkChangeResets() {
        monitor.handleAvailable("wifi")
        monitor.handleAvailable("lte")
        verify(exactly = 1) { selector.reset() }
    }

    @Test
    fun lossThenAvailableResets() {
        monitor.handleAvailable("wifi")
        monitor.handleLost("wifi")
        monitor.handleAvailable("wifi")
        verify(exactly = 1) { selector.reset() }
    }
}
