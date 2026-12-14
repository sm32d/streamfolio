package uk.sume.news

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import uk.sume.streamfolio.data.network.UserAgentFallbackInterceptor

class UserAgentFallbackInterceptorTest {

    private lateinit var server: MockWebServer
    private val client = OkHttpClient.Builder()
        .addInterceptor(UserAgentFallbackInterceptor("StreamFolio/test"))
        .build()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun get(userAgent: String): Int =
        client.newCall(Request.Builder().url(server.url("/feed")).header("User-Agent", userAgent).build())
            .execute().use { it.code }

    @Test
    fun refusedBrowserRequest_isRetriedOnceAsTheApp() {
        server.enqueue(MockResponse().setResponseCode(403))
        server.enqueue(MockResponse().setBody("ok"))

        assertEquals(200, get("Mozilla/5.0 test"))
        assertEquals("Mozilla/5.0 test", server.takeRequest().getHeader("User-Agent"))
        assertEquals("StreamFolio/test", server.takeRequest().getHeader("User-Agent"))
    }

    @Test
    fun successfulRequest_isNotRetried() {
        server.enqueue(MockResponse().setBody("ok"))

        assertEquals(200, get("Mozilla/5.0 test"))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun refusalOfTheRetry_isReturnedWithoutLooping() {
        server.enqueue(MockResponse().setResponseCode(403))
        server.enqueue(MockResponse().setResponseCode(406))

        assertEquals(406, get("Mozilla/5.0 test"))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun rateLimitAndNonBrowserRequests_areNotRetried() {
        server.enqueue(MockResponse().setResponseCode(429))
        server.enqueue(MockResponse().setResponseCode(403))

        assertEquals(429, get("Mozilla/5.0 test"))
        assertEquals(403, get("StreamFolio/1.0 (link-only)"))
        assertEquals(2, server.requestCount)
    }
}
