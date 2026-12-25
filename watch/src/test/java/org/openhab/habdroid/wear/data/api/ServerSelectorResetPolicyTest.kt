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

    @Test
    fun failOverTable() {
        val connectTimeout = SocketTimeoutException("failed to connect to /10.0.0.2 (port 8080) after 10000ms")
        val readTimeout = SocketTimeoutException("timeout")
        for (method in listOf("GET", "HEAD")) {
            assertTrue(shouldFailOver(method, UnknownHostException("h")))
            assertTrue(shouldFailOver(method, NoRouteToHostException()))
            assertTrue(shouldFailOver(method, ConnectException()))
            assertTrue(shouldFailOver(method, connectTimeout))
            assertTrue(shouldFailOver(method, readTimeout))
            assertFalse(shouldFailOver(method, SocketException("Software caused connection abort")))
            assertFalse(shouldFailOver(method, IOException("unexpected end of stream")))
        }
        for (method in listOf("POST", "PUT", "DELETE")) {
            assertTrue(shouldFailOver(method, UnknownHostException("h")))
            assertTrue(shouldFailOver(method, NoRouteToHostException()))
            assertTrue(shouldFailOver(method, ConnectException()))
            assertTrue(shouldFailOver(method, connectTimeout))
            assertFalse(shouldFailOver(method, readTimeout))
            assertFalse(shouldFailOver(method, SocketTimeoutException("Read timed out")))
            assertFalse(shouldFailOver(method, SocketException("Connection reset")))
            assertFalse(shouldFailOver(method, IOException("unexpected end of stream")))
        }
        assertFalse(shouldFailOver("GET", null))
        assertTrue(shouldFailOver("POST", IOException("wrapped", ConnectException())))
    }
}
