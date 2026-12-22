package org.openhab.habdroid.wear.data.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ItemTopicsTest {
    @Test
    fun plainStateChange() = assertEquals("FT_Light1", ItemTopics.changedItem("openhab/items/FT_Light1/statechanged"))

    @Test
    fun groupStateChangeReportsTheGroup() =
        assertEquals("FT_GroupDimmer", ItemTopics.changedItem("openhab/items/FT_GroupDimmer/FT_DimmerG1/statechanged"))

    @Test
    fun otherTopicsAreIgnored() {
        assertNull(ItemTopics.changedItem("openhab/items/FT_Light1/command"))
        assertNull(ItemTopics.changedItem("openhab/items/FT_Light1/stateupdated"))
        assertNull(ItemTopics.changedItem("openhab/items/G/M/stateupdated"))
        assertNull(ItemTopics.changedItem("openhab/things/x/status"))
        assertNull(ItemTopics.changedItem("openhab/items/x"))
    }

    @Test
    fun filterAddsGroupTopicOnlyForGroups() {
        val filter = ItemTopics.filterFor(setOf("FT_Light1", "FT_GroupDimmer"), groups = setOf("FT_GroupDimmer"))
        assertEquals(
            setOf(
                "openhab/items/FT_Light1/statechanged",
                "openhab/items/FT_GroupDimmer/statechanged",
                "openhab/items/FT_GroupDimmer/*/statechanged"
            ),
            filter.split(",").toSet()
        )
    }
}
