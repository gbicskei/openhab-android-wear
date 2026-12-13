package org.openhab.habdroid.wear.phone.ui.tiledesign.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IconifyIconsTest {

    @Test
    fun searchUrl_encodesQuery() {
        assertEquals(
            "https://api.iconify.design/search?query=heat+pump%26x&prefix=mdi&limit=60",
            IconifyIcons.searchUrl("heat pump&x", "mdi")
        )
    }

    @Test
    fun batchUrl_joinsNames() {
        assertEquals(
            "https://api.iconify.design/material-symbols.json?icons=home,mode-heat-rounded",
            IconifyIcons.batchUrl("material-symbols", listOf("home", "mode-heat-rounded"))
        )
    }

    @Test
    fun parseSearch_stripsPrefix() {
        val body = """{"icons":["mdi:home","mdi:home-outline"],"total":2}"""
        assertEquals(listOf("home", "home-outline"), IconifyIcons.parseSearch(body, "mdi"))
    }

    @Test
    fun parseSearch_missingIcons_isEmpty() {
        assertEquals(emptyList<String>(), IconifyIcons.parseSearch("{}", "mdi"))
    }

    @Test
    fun parseBatch_buildsSvgWithRootSize() {
        val body = """{"prefix":"mdi","width":24,"height":24,
            "icons":{"home":{"body":"<path d=\"M1\"/>"}},"not_found":["nope"]}"""
        val svgs = IconifyIcons.parseBatch(body)
        assertEquals(setOf("home"), svgs.keys)
        assertEquals(
            """<svg xmlns="http://www.w3.org/2000/svg" width="24" height="24" viewBox="0 0 24 24"><path d="M1"/></svg>""",
            svgs["home"]
        )
    }

    @Test
    fun parseBatch_iconSizeOverridesRoot_andDefaultsTo16() {
        val body = """{"icons":{"a":{"body":"<g/>","width":32,"left":-2},"b":{"body":"<g/>"}}}"""
        val svgs = IconifyIcons.parseBatch(body)
        assertTrue(svgs["a"]!!.contains("""width="32" height="16" viewBox="-2 0 32 16""""))
        assertTrue(svgs["b"]!!.contains("""viewBox="0 0 16 16""""))
    }

    @Test
    fun parseBatch_resolvesAliasToParent() {
        val body = """{"width":24,"height":24,"icons":{"redo":{"body":"<r/>"}},
            "aliases":{"arrow":{"parent":"redo"}}}"""
        val svgs = IconifyIcons.parseBatch(body)
        assertEquals(svgs["redo"], svgs["arrow"])
    }

    @Test
    fun parseBatch_skipsTransformedAliasesAndMissingParents() {
        val body = """{"icons":{"redo":{"body":"<r/>"}},
            "aliases":{"undo":{"parent":"redo","hFlip":true},"turn":{"parent":"redo","rotate":1},
            "orphan":{"parent":"missing"}}}"""
        val svgs = IconifyIcons.parseBatch(body)
        assertFalse(svgs.containsKey("undo"))
        assertFalse(svgs.containsKey("turn"))
        assertFalse(svgs.containsKey("orphan"))
        assertTrue(svgs.containsKey("redo"))
    }
}
