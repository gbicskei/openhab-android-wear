package org.openhab.habdroid.wear.phone.data

import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class ConnectionTesterConfigVersionTest {
    private lateinit var server: MockWebServer
    private lateinit var tester: ConnectionTester

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        tester = ConnectionTester(OkHttpClient(), mockk(relaxed = true))
    }

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun sendsBearerHeaderAndParsesVersion() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"config":{"configVersion":3.0}}"""))
        val local = LocalServerConfig(serverUrl = server.url("/").toString(), apiToken = "tok123")

        val version = tester.fetchConfigVersion(local.serverUrl, local.resolveAuthHeader())

        assertEquals(3, version)
        assertEquals("Bearer tok123", server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun sendsNoAuthorizationWhenHeaderNull() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"config":{"configVersion":7}}"""))

        val version = tester.fetchConfigVersion(server.url("/").toString(), null)

        assertEquals(7, version)
        assertNull(server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun returnsNullOnUnauthorized() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401))

        assertNull(tester.fetchConfigVersion(server.url("/").toString(), "Bearer x"))
    }
}
