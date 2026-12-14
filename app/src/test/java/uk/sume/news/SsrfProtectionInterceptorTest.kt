package uk.sume.news

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import uk.sume.streamfolio.data.network.SsrfProtectionInterceptor
import java.io.IOException
import java.net.InetAddress

/**
 * End-to-end wiring check: the interceptor must be installed as a *network* interceptor so it sees
 * the address of every connection, including redirect hops. MockWebServer listens on loopback, which
 * is exactly the kind of address that has to be refused.
 */
class SsrfProtectionInterceptorTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.enqueue(MockResponse().setBody("secret"))
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun networkInterceptor_blocksConnectionToLoopback() {
        val client = OkHttpClient.Builder().addNetworkInterceptor(SsrfProtectionInterceptor()).build()
        try {
            client.newCall(Request.Builder().url(server.url("/")).build()).execute().close()
            fail("request to a loopback address must be blocked")
        } catch (e: IOException) {
            assertTrue(e.message.orEmpty().contains("SSRF protection"))
        }
        assertEquals("the request must not reach the server", 0, server.requestCount)
    }

    /**
     * A "public" host (127.0.0.1, allowed by the injected check) redirects to an "internal" one
     * (127.0.0.2). Binding 127.0.0.2 works on Linux and Windows, not on a default macOS setup.
     */
    private fun withRedirectToInternal(block: (start: Request, internal: MockWebServer) -> Unit) {
        val internal = MockWebServer()
        internal.enqueue(MockResponse().setBody("secret"))
        internal.start(InetAddress.getByName("127.0.0.2"), 0)
        val public = MockWebServer()
        public.enqueue(
            MockResponse().setResponseCode(302).addHeader("Location", "http://127.0.0.2:${internal.port}/")
        )
        public.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            block(Request.Builder().url("http://127.0.0.1:${public.port}/").build(), internal)
        } finally {
            public.shutdown()
            internal.shutdown()
        }
    }

    private val onlyFirstHostIsPublic: (InetAddress) -> Boolean = { it.hostAddress == "127.0.0.1" }

    @Test
    fun redirectToInternalAddress_isBlocked() = withRedirectToInternal { start, internal ->
        val client = OkHttpClient.Builder()
            .addNetworkInterceptor(SsrfProtectionInterceptor(onlyFirstHostIsPublic))
            .build()
        try {
            client.newCall(start).execute().close()
            fail("the redirect hop must be blocked")
        } catch (e: IOException) {
            assertTrue(e.message.orEmpty().contains("SSRF protection"))
        }
        assertEquals("the redirected request must not be sent", 0, internal.requestCount)
    }

    @Test
    fun applicationInterceptor_wouldMissTheRedirect() = withRedirectToInternal { start, internal ->
        // Documents the original bug: installed with addInterceptor, only the first URL is checked.
        val client = OkHttpClient.Builder()
            .addInterceptor(SsrfProtectionInterceptor(onlyFirstHostIsPublic))
            .build()
        client.newCall(start).execute().close()
        assertEquals(1, internal.requestCount)
    }

    @Test
    fun withoutTheInterceptor_theSameRequestSucceeds() {
        // Control: proves the block above comes from the interceptor, not from the test setup.
        val client = OkHttpClient.Builder().build()
        client.newCall(Request.Builder().url(server.url("/")).build()).execute().use {
            assertEquals(200, it.code)
        }
    }
}
