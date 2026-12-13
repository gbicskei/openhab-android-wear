package org.openhab.habdroid.wear.data.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ItemStatesParserTest {
    @Test fun parsesInitialPayload() {
        val data = """{"Gate":{"state":"CLOSED","displayState":"Closed"},"Light":{"state":"ON"}}"""
        assertEquals(mapOf("Gate" to "CLOSED", "Light" to "ON"), ItemStatesParser.parse(data))
    }

    @Test fun acceptsPlainStringValuesAndArrays() {
        assertEquals(mapOf("A" to "1"), ItemStatesParser.parse("""{"A":"1"}"""))
        assertEquals(mapOf("A" to "1", "B" to "2"), ItemStatesParser.parse("""[{"A":{"state":"1"}},{"B":{"state":"2"}}]"""))
    }

    @Test fun keepsQuantityStatesVerbatim() {
        assertEquals(mapOf("T" to "22.5 °C"), ItemStatesParser.parse("""{"T":{"state":"22.5 °C"}}"""))
    }

    @Test fun malformedOrUnexpectedYieldsNothing() {
        assertTrue(ItemStatesParser.parse("not json").isEmpty())
        assertTrue(ItemStatesParser.parse("""{"A":{"displayState":"x"}}""").isEmpty())
        assertTrue(ItemStatesParser.parse("42").isEmpty())
    }
}
