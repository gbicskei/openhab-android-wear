package org.openhab.habdroid.wear.data.api

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class ServerSelectorResetPolicyTest {
    @Test
    fun resetsAtTheStartOfAConnection() {
        assertTrue(shouldResetServerSelector(connectionStart = true, lastFailure = null))
    }

    @Test
    fun eventTimeoutAndLongSessionEndsDoNotReset() {
        // Timeout: no failure recorded. Long session dropped by the server: closed/aborted socket.
        assertFalse(shouldResetServerSelector(false, null))
        assertFalse(shouldResetServerSelector(false, SocketException("Software caused connection abort")))
        assertFalse(shouldResetServerSelector(false, IOException("unexpected end of stream")))
    }

    @Test
    fun failuresThatSuggestANetworkChangeReset() {
        assertTrue(shouldResetServerSelector(false, UnknownHostException("openhab.example")))
        assertTrue(shouldResetServerSelector(false, NoRouteToHostException()))
        assertTrue(shouldResetServerSelector(false, ConnectException("Network is unreachable")))
        assertTrue(shouldResetServerSelector(false, SocketTimeoutException("connect timed out")))
    }

    @Test
    fun wrappedCausesAreFound() {
        assertTrue(failureSuggestsNetworkChange(IOException("wrapped", UnknownHostException("x"))))
        assertFalse(failureSuggestsNetworkChange(IOException("wrapped", IllegalStateException())))
        assertFalse(failureSuggestsNetworkChange(null))
    }
}
