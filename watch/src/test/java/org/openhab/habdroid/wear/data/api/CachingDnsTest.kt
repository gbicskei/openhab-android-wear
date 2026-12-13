package org.openhab.habdroid.wear.data.api

import android.content.Context
import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import java.net.InetAddress

class CachingDnsTest {
    @Test
    fun writesPreferencesOnlyWhenAddressesChange() {
        val editor = mockk<SharedPreferences.Editor>(relaxed = true)
        every { editor.putString(any(), any()) } returns editor
        val prefs = mockk<SharedPreferences>(relaxed = true)
        every { prefs.all } returns emptyMap<String, Any?>()
        every { prefs.edit() } returns editor
        val context = mockk<Context>()
        every { context.getSharedPreferences(any(), any()) } returns prefs
        val dns = CachingDns(context)

        val a = listOf(InetAddress.getByAddress(byteArrayOf(10, 0, 0, 1)))
        val b = listOf(InetAddress.getByAddress(byteArrayOf(10, 0, 0, 2)))

        dns.recordResolved("host", a)
        dns.recordResolved("host", a)
        verify(exactly = 1) { editor.putString("host", "10.0.0.1") }

        dns.recordResolved("host", b)
        verify(exactly = 1) { editor.putString("host", "10.0.0.2") }
    }
}
