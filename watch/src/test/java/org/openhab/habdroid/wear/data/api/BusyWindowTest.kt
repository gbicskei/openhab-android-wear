package org.openhab.habdroid.wear.data.api

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BusyWindowTest {
    private val w = BusyWindow(minBusyMs = 1_000L)

    @Test
    fun idleWithoutRequests() = assertFalse(w.isBusy(0))

    @Test
    fun shortRequestStaysVisibleForTheMinimum() {
        w.begin(1_000)
        w.end(1_100) // 100 ms request
        assertTrue(w.isBusy(1_500))
        assertTrue(w.isBusy(1_999))
        assertFalse(w.isBusy(2_000))
    }

    @Test
    fun longRequestEndsWhenItEnds() {
        w.begin(0)
        assertTrue(w.isBusy(3_000))
        w.end(3_000)
        assertFalse(w.isBusy(3_000))
    }

    @Test
    fun overlappingRequestsStayBusyUntilTheLastEnds() {
        w.begin(0)
        w.begin(200)
        w.end(1_500)
        assertTrue(w.isBusy(1_600)) // one still in flight
        w.end(2_500)
        assertFalse(w.isBusy(2_500))
    }

    @Test
    fun requestInTheTailKeepsTheBurstStart() {
        w.begin(0); w.end(100) // busy until 1000
        w.begin(500); w.end(600) // still the same burst
        assertTrue(w.isBusy(999))
        assertFalse(w.isBusy(1_000))
    }

    @Test
    fun unbalancedEndIsIgnored() {
        w.end(0)
        assertFalse(w.isBusy(0))
    }
}
