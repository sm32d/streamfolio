package uk.sume.streamfolio.data.network

import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.Response
import uk.sume.streamfolio.util.UrlSecurityValidator
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException

/**
 * OkHttp **network** interceptor that blocks a request when the address the connection was actually
 * made to is a private, loopback, link-local or otherwise reserved address.
 *
 * It must be installed with `addNetworkInterceptor`, not `addInterceptor`: application interceptors
 * run once for the original URL, so a public host that answers with a redirect to an internal address
 * would never be checked. Network interceptors run for every hop, and [Interceptor.Chain.connection]
 * exposes the address OkHttp really connected to, so there is no second DNS lookup an attacker could
 * answer differently (DNS rebinding).
 *
 * Hostnames are additionally filtered before connecting by [SsrfSafeDns].
 */
class SsrfProtectionInterceptor(
    // Injectable only so tests can treat one loopback address as "public" and exercise redirects.
    private val isAddressSafe: (InetAddress) -> Boolean = UrlSecurityValidator::isResolvedAddressSafe
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val host = request.url.host

        val connected: InetAddress? = chain.connection()?.route()?.socketAddress?.address
        val address = connected ?: runCatching { InetAddress.getByName(host) }.getOrNull()
        if (address != null && !isAddressSafe(address)) {
            throw IOException("SSRF protection: request to $host resolves to a private/internal address")
        }

        return chain.proceed(request)
    }
}

/**
 * DNS resolver that refuses hostnames resolving to any private or reserved address, so OkHttp never
 * opens a socket to one. OkHttp skips DNS for IP-literal hosts; [SsrfProtectionInterceptor] covers those.
 */
class SsrfSafeDns(private val delegate: Dns = Dns.SYSTEM) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val addresses = delegate.lookup(hostname)
        if (addresses.any { !UrlSecurityValidator.isResolvedAddressSafe(it) }) {
            throw UnknownHostException("SSRF protection: $hostname resolves to a private/internal address")
        }
        return addresses
    }
}
