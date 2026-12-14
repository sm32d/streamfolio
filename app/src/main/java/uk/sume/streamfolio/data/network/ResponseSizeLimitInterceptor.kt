package uk.sume.streamfolio.data.network

import okhttp3.Interceptor
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.buffer
import java.io.IOException

/**
 * Fails a response whose body is larger than [maxBytes], so that a huge or endless feed, page or
 * image cannot exhaust memory or storage.
 *
 * Add it as an application interceptor: it then counts decompressed bytes, which also covers
 * gzip bombs.
 */
class ResponseSizeLimitInterceptor(private val maxBytes: Long) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        val body = response.body ?: return response

        if (body.contentLength() > maxBytes) {
            response.close()
            throw tooLarge()
        }

        val limited = object : ForwardingSource(body.source()) {
            private var total = 0L

            override fun read(sink: Buffer, byteCount: Long): Long {
                val read = super.read(sink, byteCount)
                if (read > 0) {
                    total += read
                    if (total > maxBytes) throw tooLarge()
                }
                return read
            }
        }.buffer()

        return response.newBuilder()
            .body(limited.asResponseBody(body.contentType(), body.contentLength()))
            .build()
    }

    private fun tooLarge() = IOException("Response larger than $maxBytes bytes")

    companion object {
        /** Feeds, article pages and the source list. */
        const val MAX_TEXT_BYTES = 10L * 1024 * 1024
        const val MAX_IMAGE_BYTES = 20L * 1024 * 1024
    }
}
