package org.openhab.habdroid.wear.phone.data

import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Result mapping of the connection checks, whose responses are now closed with `use`. */
class ConnectionTesterResponseTest {
    private lateinit var server: MockWebServer
    private lateinit var tester: ConnectionTester

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        tester = ConnectionTester(OkHttpClient(), mockk(relaxed = true))
    }

    @After
    fun tearDown() = server.shutdown()

    private val url get() = server.url("/").toString()

    @Test
    fun testConnectionMapsStatusCodes() = runBlocking {
        server.enqueue(MockResponse().setBody("[]"))
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(MockResponse().setResponseCode(500))
        assertTrue(tester.testConnection(url, "", "").isSuccess)
        assertTrue(tester.testConnection(url, "", "").exceptionOrNull() is InvalidCredentialsException)
        assertTrue(tester.testConnection(url, "", "").exceptionOrNull() is ServerNotFoundException)
        assertTrue(tester.testConnection(url, "", "").exceptionOrNull() is ConnectionException)
    }

    @Test
    fun testConfigConnectionReadsWritesAndDeletes() = runBlocking {
        server.enqueue(MockResponse().setBody("[]"))
        server.enqueue(MockResponse().setResponseCode(200))
        server.enqueue(MockResponse().setResponseCode(200))
        assertTrue(tester.testConfigConnection(url, "", "", "tok").isSuccess)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun fetchOpenHabVersionParsesAndHandlesFailure() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"version":"1","runtimeInfo":{"version":"5.2.1"}}"""))
        server.enqueue(MockResponse().setResponseCode(500))
        assertEquals("5.2.1", tester.fetchOpenHabVersion(url, "", ""))
        assertNull(tester.fetchOpenHabVersion(url, "", ""))
    }

    @Test
    fun checkFcmReadyReflectsStatus() = runBlocking {
        server.enqueue(MockResponse().setBody("{}"))
        server.enqueue(MockResponse().setResponseCode(503))
        assertTrue(tester.checkFcmReady(url, "", ""))
        assertEquals(false, tester.checkFcmReady(url, "", ""))
    }
}
