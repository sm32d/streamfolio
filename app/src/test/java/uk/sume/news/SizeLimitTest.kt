package uk.sume.news

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import okio.GzipSink
import okio.buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import uk.sume.streamfolio.data.network.ResponseSizeLimitInterceptor
import uk.sume.streamfolio.util.limitedTo
import java.io.ByteArrayInputStream
import java.io.IOException

class SizeLimitTest {

    private val server = MockWebServer()
    private val client = OkHttpClient.Builder()
        .addInterceptor(ResponseSizeLimitInterceptor(1_000))
        .build()

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.shutdown()

    private fun fetch(): String =
        client.newCall(Request.Builder().url(server.url("/")).build()).execute().use { it.body!!.string() }

    @Test
    fun `body within the limit is returned`() {
        server.enqueue(MockResponse().setBody("a".repeat(1_000)))

        assertEquals(1_000, fetch().length)
    }

    @Test
    fun `declared length over the limit is refused`() {
        server.enqueue(MockResponse().setBody("a".repeat(1_001)))

        assertThrows(IOException::class.java) { fetch() }
    }

    @Test
    fun `chunked body over the limit is refused`() {
        server.enqueue(MockResponse().setChunkedBody("a".repeat(5_000), 256))

        assertThrows(IOException::class.java) { fetch() }
    }

    @Test
    fun `small gzip body that expands past the limit is refused`() {
        val compressed = Buffer()
        GzipSink(compressed).buffer().use { it.writeUtf8("a".repeat(100_000)) }
        server.enqueue(MockResponse().addHeader("Content-Encoding", "gzip").setBody(compressed))

        assertThrows(IOException::class.java) { fetch() }
    }

    @Test
    fun `import stream stops at the limit`() {
        val bytes = ByteArray(100)

        assertEquals(100, ByteArrayInputStream(bytes).limitedTo(100).readBytes().size)
        assertThrows(IOException::class.java) { ByteArrayInputStream(bytes).limitedTo(99).readBytes() }
    }
}
