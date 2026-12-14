package uk.sume.news

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import uk.sume.streamfolio.data.network.HttpsRedirectInterceptor

class HttpsRedirectInterceptorTest {

    private val server = MockWebServer()

    // Redirects are not followed, so the test can read the rewritten header.
    private val client = OkHttpClient.Builder()
        .followRedirects(false)
        .addNetworkInterceptor(HttpsRedirectInterceptor())
        .build()

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.shutdown()

    private fun locationFor(location: String): String? {
        server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", location))
        return client.newCall(Request.Builder().url(server.url("/")).build()).execute()
            .use { it.header("Location") }
    }

    @Test
    fun `cleartext redirect is upgraded`() {
        assertEquals("https://example.com/feed?a=1", locationFor("http://example.com/feed?a=1"))
    }

    @Test
    fun `https and relative redirects are left alone`() {
        assertEquals("https://example.com/feed", locationFor("https://example.com/feed"))
        assertEquals("/feed", locationFor("/feed"))
    }
}
