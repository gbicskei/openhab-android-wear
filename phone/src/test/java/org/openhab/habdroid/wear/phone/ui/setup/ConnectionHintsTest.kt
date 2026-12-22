package org.openhab.habdroid.wear.phone.ui.setup

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionHintsTest {
    @Test fun publicHostWithoutLocalServerShowsTip() {
        assertTrue(shouldShowLocalServerTip("https://openhab.example.com", false))
        assertTrue(shouldShowLocalServerTip("https://myopenhab.org", false))
        assertTrue(shouldShowLocalServerTip("openhab.example.com:8443", false))
        assertTrue(shouldShowLocalServerTip("http://8.8.8.8:8080", false))
    }

    @Test fun noTipWhenWatchMayUseLocalServer() =
        assertFalse(shouldShowLocalServerTip("https://openhab.example.com", true))

    @Test fun noTipForLocalHosts() {
        assertFalse(shouldShowLocalServerTip("http://192.168.1.10:8080", false))
        assertFalse(shouldShowLocalServerTip("http://10.0.0.5", false))
        assertFalse(shouldShowLocalServerTip("http://172.20.1.1", false))
        assertFalse(shouldShowLocalServerTip("http://openhab:8080", false))
        assertFalse(shouldShowLocalServerTip("http://openhab.local:8080", false))
        assertFalse(shouldShowLocalServerTip("http://localhost:8080", false))
    }

    @Test fun noTipForBlankOrInvalid() {
        assertFalse(shouldShowLocalServerTip("", false))
        assertFalse(shouldShowLocalServerTip("   ", false))
    }
}
