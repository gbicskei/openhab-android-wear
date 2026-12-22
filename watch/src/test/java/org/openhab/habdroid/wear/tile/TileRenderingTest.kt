package org.openhab.habdroid.wear.tile

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.openhab.habdroid.wear.data.icon.IconState

@OptIn(ExperimentalCoroutinesApi::class)
class TileRenderingTest {
    private fun slot(
        icon: String = "light",
        state: String = "ON",
        iconState: IconState = IconState.ACTIVE,
        label: String = "Lamp",
        text: String? = null,
        hideLabel: Boolean = false
    ) = SlotRender("icon_main_1", icon, state, iconState, label, text, hideLabel)

    private fun version(vararg slots: SlotRender, theme: Int = 1, loaded: Boolean = true, nonce: Int = 0) =
        TileResourceVersion.compute(slots.toList(), theme, loaded, nonce)

    @Test
    fun sameInputsGiveSameVersion() {
        assertEquals(version(slot()), version(slot()))
    }

    @Test
    fun anyVisibleChangeChangesVersion() {
        val base = version(slot())
        assertNotEquals(base, version(slot(iconState = IconState.INACTIVE)))
        assertNotEquals(base, version(slot(label = "Other")))
        assertNotEquals(base, version(slot(hideLabel = true)))
        assertNotEquals(base, version(slot(text = "21 °C")))
        assertNotEquals(base, version(slot(icon = "heating")))
        assertNotEquals(base, version(slot(), theme = 2))
        assertNotEquals(base, version(slot(), loaded = false))
        assertNotEquals(base, version(slot(), nonce = 1))
    }

    @Test
    fun stateOnlyMattersForOpenHabIcons() {
        assertNotEquals(version(slot(state = "ON")), version(slot(state = "OFF")))
        assertEquals(
            version(slot(icon = "material:lock", state = "ON")),
            version(slot(icon = "material:lock", state = "OFF"))
        )
    }

    @Test
    fun coalescerRunsAtMostOncePerWindowAndKeepsLastChange() = runTest {
        var runs = 0
        val c = UpdateCoalescer(this, 2_000L, { currentTime }) { runs++ }
        c.request() // runs immediately
        assertEquals(1, runs)
        repeat(10) { c.request() } // burst inside the window
        assertEquals(1, runs)
        advanceTimeBy(1_999)
        assertEquals(1, runs)
        advanceTimeBy(2)
        assertEquals(2, runs) // one trailing run
        advanceTimeBy(10_000)
        assertEquals(2, runs)
    }

    @Test
    fun coalescerRunsImmediatelyAfterQuietPeriod() = runTest {
        var runs = 0
        val c = UpdateCoalescer(this, 2_000L, { currentTime }) { runs++ }
        c.request()
        advanceTimeBy(5_000)
        c.request()
        assertEquals(2, runs)
    }

    @Test
    fun cancelDropsPendingRun() = runTest {
        var runs = 0
        val c = UpdateCoalescer(this, 2_000L, { currentTime }) { runs++ }
        c.request()
        c.request()
        c.cancel()
        advanceTimeBy(10_000)
        assertEquals(1, runs)
    }
}
