package org.openhab.habdroid.wear.shared

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SupportedLanguagesTest {
    @Test
    fun hasFortyUniqueTags() {
        assertEquals(40, SupportedLanguages.TAGS.size)
        assertEquals(40, SupportedLanguages.TAGS.toSet().size)
    }

    @Test
    fun tagsParseAndNamesAreNonEmpty() {
        for (tag in SupportedLanguages.TAGS) {
            val locale = Locale.forLanguageTag(tag)
            assertTrue("$tag does not parse", locale.language.isNotEmpty())
            assertTrue("$tag has no name", SupportedLanguages.displayName(tag).isNotBlank())
        }
    }

    @Test
    fun namesAreInTheirOwnLanguage() {
        assertEquals("Deutsch", SupportedLanguages.displayName("de"))
        assertNotEquals(SupportedLanguages.displayName("zh-TW"), SupportedLanguages.displayName("zh-CN"))
        assertNotEquals(SupportedLanguages.displayName("pt-PT"), SupportedLanguages.displayName("pt-BR"))
    }

    @Test
    fun normalizeDropsUnknownTags() {
        assertEquals("fi", SupportedLanguages.normalize("fi"))
        assertEquals("", SupportedLanguages.normalize("ar"))
        assertEquals("", SupportedLanguages.normalize("xx-garbage"))
        assertEquals("", SupportedLanguages.normalize(null))
        assertEquals("", SupportedLanguages.normalize(""))
    }
}
