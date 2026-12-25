package org.openhab.habdroid.wear.phone.util

import android.content.Context
import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class AppLanguageTest {

    private val values = mutableMapOf<String, String>()
    private lateinit var context: Context

    @Before
    fun setUp() {
        values.clear()
        val editor = mockk<SharedPreferences.Editor>()
        every { editor.putString(any(), any()) } answers {
            values[firstArg()] = secondArg()
            editor
        }
        every { editor.apply() } returns Unit
        val prefs = mockk<SharedPreferences>()
        every { prefs.getString(any(), any()) } answers { values[firstArg()] ?: secondArg() }
        every { prefs.edit() } returns editor
        context = mockk()
        every { context.applicationContext } returns context
        every { context.getSharedPreferences(any(), any()) } returns prefs
    }

    @Test
    fun `nothing stored means system language`() {
        assertEquals("", AppLanguage.stored(context))
    }

    @Test
    fun `stored language round trip`() {
        AppLanguage.apply(context, "de")
        assertEquals("de", AppLanguage.stored(context))
        AppLanguage.apply(context, "zh-TW")
        assertEquals("zh-TW", AppLanguage.stored(context))
        AppLanguage.apply(context, "")
        assertEquals("", AppLanguage.stored(context))
    }

    @Test
    fun `unsupported language is stored as system language`() {
        AppLanguage.apply(context, "xx")
        assertEquals("", AppLanguage.stored(context))
        values["tag"] = "klingon"
        assertEquals("", AppLanguage.stored(context))
    }

    @Test
    fun `stored choice applies where the system keeps no per-app language`() {
        assertEquals("fr", AppLanguage.resolve(stored = "fr", systemTag = null))
        assertEquals("", AppLanguage.resolve(stored = "", systemTag = null))
    }

    @Test
    fun `system per-app language wins over the stored choice`() {
        assertEquals("hu", AppLanguage.resolve(stored = "fr", systemTag = "hu"))
        assertEquals("", AppLanguage.resolve(stored = "fr", systemTag = ""))
        assertEquals("", AppLanguage.resolve(stored = "fr", systemTag = "xx"))
    }

    @Test
    fun `reconcile keeps the stored choice below Android 13`() {
        AppLanguage.apply(context, "nl")
        assertEquals("nl", AppLanguage.reconcile(context))
        assertEquals("nl", AppLanguage.stored(context))
    }
}
