package org.openhab.habdroid.wear.tile

import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.LayoutElementBuilders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TileLayoutTest {
    private val content = LayoutElementBuilders.Spacer.Builder().setWidth(dp(10f)).setHeight(dp(10f)).build()

    private fun check(left: Float, top: Float) {
        val box = positionedBox(480f, 400f, left, top, content)
        assertEquals(LayoutElementBuilders.HORIZONTAL_ALIGN_LEFT, box.horizontalAlignment!!.value)
        assertEquals(LayoutElementBuilders.VERTICAL_ALIGN_TOP, box.verticalAlignment!!.value)
        val padding = box.modifiers!!.padding!!
        assertFalse(padding.getRtlAware()!!.value)
        assertEquals(left, padding.start!!.value, 0f)
        assertEquals(top, padding.top!!.value, 0f)
        assertEquals(480f, (box.width as androidx.wear.protolayout.DimensionBuilders.DpProp).value, 0f)
        assertEquals(400f, (box.height as androidx.wear.protolayout.DimensionBuilders.DpProp).value, 0f)
        assertEquals(1, box.contents.size)
    }

    @Test
    fun zeroOffset() = check(0f, 0f)

    @Test
    fun nonZeroOffset() = check(176f, 22.5f)
}
