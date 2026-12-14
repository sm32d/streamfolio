package uk.sume.news

import okhttp3.Dns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import uk.sume.streamfolio.data.network.SsrfSafeDns
import uk.sume.streamfolio.util.UrlSecurityValidator
import java.net.InetAddress
import java.net.UnknownHostException

class UrlSecurityValidatorTest {

    private fun safe(url: String, requireHttps: Boolean = false) =
        UrlSecurityValidator.isUrlSafe(url, requireHttps)

    @Test
    fun publicUrls_areAllowed() {
        assertTrue(safe("https://www.bbc.co.uk/news/rss.xml"))
        assertTrue(safe("http://example.com/feed"))
        assertTrue(safe("https://93.184.216.34/feed"))
        assertTrue(safe("example.com/feed")) // scheme-less input is normalised to https
    }

    @Test
    fun privateAndLoopbackIpv4Literals_areBlocked() {
        listOf(
            "http://127.0.0.1/", "http://127.1.2.3/", "http://10.0.0.1/", "http://172.16.0.1/",
            "http://172.31.255.255/", "http://192.168.1.1/", "http://169.254.169.254/latest/meta-data/",
            "http://100.64.0.1/", "http://0.0.0.0/", "http://224.0.0.1/", "http://255.255.255.255/"
        ).forEach { assertFalse("$it should be blocked", safe(it)) }
    }

    @Test
    fun rangeBoundaries_areNotOverBlocked() {
        assertTrue(safe("http://172.15.0.1/"))
        assertTrue(safe("http://172.32.0.1/"))
        assertTrue(safe("http://100.63.0.1/"))
        assertTrue(safe("http://100.128.0.1/"))
    }

    @Test
    fun blockedHostnames_areRejected() {
        listOf(
            "http://localhost/", "http://LOCALHOST:8080/", "http://metadata.google.internal/",
            "http://metadata.azure.internal/", "http://instance-data/"
        ).forEach { assertFalse("$it should be blocked", safe(it)) }
    }

    @Test
    fun ipv6Literals_privateOnesAreBlocked() {
        listOf(
            "http://[::1]/", "http://[::]/", "http://[fe80::1]/", "http://[fc00::1]/",
            "http://[fd12:3456:789a::1]/", "http://[::ffff:127.0.0.1]/", "http://[::ffff:10.0.0.1]/",
            "http://[ff02::1]/"
        ).forEach { assertFalse("$it should be blocked", safe(it)) }
    }

    @Test
    fun ipv6Literals_publicOnesAreAllowed() {
        assertTrue(safe("http://[2606:4700:4700::1111]/"))
    }

    @Test
    fun numericShorthandHosts_areBlocked() {
        listOf("http://2130706433/", "http://0x7f000001/", "http://0x7f.0.0.1/", "http://127.1/", "http://017700000001/")
            .forEach { assertFalse("$it should be blocked", safe(it)) }
    }

    @Test
    fun nonHttpSchemesAndGarbage_areRejected() {
        assertFalse(safe("ftp://example.com/feed"))
        assertFalse(safe("file:///etc/passwd"))
        assertFalse(safe("javascript:alert(1)"))
        assertFalse(safe(""))
        assertFalse(safe("   "))
    }

    @Test
    fun requireHttps_rejectsPlainHttp() {
        assertFalse(safe("http://example.com/feed", requireHttps = true))
        assertTrue(safe("https://example.com/feed", requireHttps = true))
    }

    @Test
    fun sanitizeUrl_returnsNormalisedUrlOrNull() {
        assertEquals("https://example.com/feed", UrlSecurityValidator.sanitizeUrl("  example.com/feed "))
        assertNull(UrlSecurityValidator.sanitizeUrl("http://127.0.0.1/"))
        assertNull(UrlSecurityValidator.sanitizeUrl("http://example.com/", requireHttps = true))
    }

    @Test
    fun normalizeToHttps_upgradesHttpAndStillValidates() {
        assertEquals("https://example.com/a", UrlSecurityValidator.normalizeToHttps("http://example.com/a"))
        assertNull(UrlSecurityValidator.normalizeToHttps("http://10.0.0.1/a"))
    }

    // ---- resolved-address checks (used by SsrfProtectionInterceptor / SsrfSafeDns) ----

    private fun resolvedSafe(literal: String) =
        UrlSecurityValidator.isResolvedAddressSafe(InetAddress.getByName(literal))

    @Test
    fun resolvedAddress_blocksInternalAndReservedRanges() {
        listOf(
            "127.0.0.1", "10.1.2.3", "172.20.0.1", "192.168.0.10", "169.254.169.254", "100.64.0.1",
            "0.0.0.0", "224.0.0.1", "240.0.0.1", "::1", "::", "fe80::1", "fc00::1", "fd00::1", "ff02::1",
            "::ffff:127.0.0.1"
        ).forEach { assertFalse("$it should be blocked", resolvedSafe(it)) }
    }

    @Test
    fun resolvedAddress_allowsPublicAddresses() {
        assertTrue(resolvedSafe("93.184.216.34"))
        assertTrue(resolvedSafe("8.8.8.8"))
        assertTrue(resolvedSafe("2606:4700:4700::1111"))
    }

    // ---- SsrfSafeDns ----

    private fun dnsReturning(vararg literals: String) = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> = literals.map { InetAddress.getByName(it) }
    }

    @Test
    fun ssrfSafeDns_passesPublicAnswers() {
        val result = SsrfSafeDns(dnsReturning("93.184.216.34")).lookup("example.com")
        assertEquals(listOf(InetAddress.getByName("93.184.216.34")), result)
    }

    @Test
    fun ssrfSafeDns_rejectsHostnameResolvingToPrivateAddress() {
        try {
            SsrfSafeDns(dnsReturning("10.0.0.5")).lookup("rebind.example.com")
            fail("expected UnknownHostException")
        } catch (_: UnknownHostException) {
        }
    }

    @Test
    fun ssrfSafeDns_rejectsMixedAnswersEvenIfOneIsPublic() {
        try {
            SsrfSafeDns(dnsReturning("93.184.216.34", "127.0.0.1")).lookup("mixed.example.com")
            fail("expected UnknownHostException")
        } catch (_: UnknownHostException) {
        }
    }
}
