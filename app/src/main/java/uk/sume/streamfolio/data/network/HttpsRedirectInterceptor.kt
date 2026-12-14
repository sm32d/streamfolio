package uk.sume.streamfolio.data.network

import okhttp3.Interceptor
import okhttp3.Response

/**
 * Turns a redirect to `http://` into one to `https://`. Some publishers (for example TechRadar and
 * RTHK feeds) redirect to cleartext addresses that also work over HTTPS, and the app does not allow
 * cleartext traffic.
 *
 * Add it as a network interceptor, so it sees each redirect before OkHttp follows it.
 */
class HttpsRedirectInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        val location = response.header("Location")
        if (!response.isRedirect || location?.startsWith("http://", ignoreCase = true) != true) {
            return response
        }
        return response.newBuilder()
            .header("Location", "https://" + location.substring(7))
            .build()
    }
}
