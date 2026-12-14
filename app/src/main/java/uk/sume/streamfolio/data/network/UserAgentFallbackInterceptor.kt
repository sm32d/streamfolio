package uk.sume.streamfolio.data.network

import okhttp3.Interceptor
import okhttp3.Response

/**
 * Retries a refused GET once while identifying honestly as StreamFolio.
 *
 * Requests go out with a mobile-browser User-Agent first, because some publishers only serve those.
 * Others (seen 2026-12-14: The Guardian, New Scientist, FAZ, fintechnews.hk, Hong Kong Free Press,
 * The Economic Times) refuse a client that claims to be Chrome but is not, and answer normally to an
 * app-identifying User-Agent. Neither value works for every publisher, so both are tried.
 *
 * Add it as an application interceptor, after any interceptor that sets the User-Agent.
 */
class UserAgentFallbackInterceptor(private val fallbackUserAgent: String) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)

        val sent = request.header("User-Agent")
        if (request.method != "GET" || sent == null || !sent.startsWith("Mozilla/") ||
            response.code !in REFUSED_CODES
        ) {
            return response
        }

        response.close()
        return chain.proceed(request.newBuilder().header("User-Agent", fallbackUserAgent).build())
    }

    companion object {
        // 302 reaches here only when it could not be followed (a bot-check page without a Location).
        private val REFUSED_CODES = setOf(302, 403, 404, 406)

        fun appUserAgent(versionName: String?): String =
            "StreamFolio/${versionName ?: "unknown"} (Android feed reader)"
    }
}
