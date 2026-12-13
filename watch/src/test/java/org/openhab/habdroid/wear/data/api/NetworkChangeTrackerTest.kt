package org.openhab.habdroid.wear.data.api

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkChangeTrackerTest {
    @Test fun firstCallbackIsNotAChange() = assertFalse(NetworkChangeTracker().onAvailable("bt"))

    @Test fun sameNetworkAgainIsNotAChange() {
        val t = NetworkChangeTracker()
        t.onAvailable("bt")
        assertFalse(t.onAvailable("bt"))
    }

    @Test fun differentNetworkIsAChange() {
        val t = NetworkChangeTracker()
        t.onAvailable("bt")
        assertTrue(t.onAvailable("wifi"))
    }

    @Test fun lossThenAvailableIsAChange() {
        val t = NetworkChangeTracker()
        t.onAvailable("bt")
        t.onLost("bt")
        assertTrue(t.onAvailable("bt"))
    }

    @Test fun resetForgetsHistory() {
        val t = NetworkChangeTracker()
        t.onAvailable("bt")
        t.onLost("bt")
        t.reset()
        assertFalse(t.onAvailable("wifi"))
    }
}
