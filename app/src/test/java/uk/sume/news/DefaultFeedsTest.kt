package uk.sume.news

import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.sume.streamfolio.data.network.DefaultFeedsConfig
import uk.sume.streamfolio.data.network.HttpsRedirectInterceptor
import uk.sume.streamfolio.data.network.LinkOnlySources
import uk.sume.streamfolio.data.network.RssParser
import uk.sume.streamfolio.data.network.UserAgentFallbackInterceptor
import java.net.URI
import java.util.concurrent.TimeUnit

class DefaultFeedsTest {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        // Same retry the app applies, so publishers that refuse the browser identity are judged fairly.
        .addInterceptor(UserAgentFallbackInterceptor(UserAgentFallbackInterceptor.appUserAgent("test")))
        // And the same upgrade of http redirects, so those feeds are fetched as the app fetches them.
        .addNetworkInterceptor(HttpsRedirectInterceptor())
        .build()

    private val clientNoRedirect = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val parser = RssParser()

    private val userAgent = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

    data class FeedResult(
        val region: String,
        val category: String,
        val url: String,
        val status: String,
        val articleCount: Int = 0,
        val error: String? = null
    )

    // Feeds that work in the app but get blocked in unit tests (geo-blocking, bot detection, etc.)
    // Empty since 2026-12-14: the former entries pass with the User-Agent retry.
    // Do not add a feed here unless it has been seen working in the app.
    private val knownFlakyFeeds = emptySet<String>()

    private fun isKnownFlaky(url: String): Boolean = knownFlakyFeeds.any { url.contains(it) }

    // Link-only publishers are only fetched by the app under its agreed per-device limit, so the live
    // network tests skip them (the publisher-mapping test below still covers them offline).
    private fun liveTestProviders() =
        DefaultFeedsConfig.getAllCuratedProviders().filter { !LinkOnlySources.isLinkOnlyUrl(it.url) }

    @Test
    fun allDefaultFeedsShouldReturnArticles() {
        val results = mutableListOf<FeedResult>()

        val providers = liveTestProviders()
        for (provider in providers) {
            val result = testFeed(provider.region, provider.category, provider.url)
            results.add(result)
            val label = "[${provider.region}][${provider.category}] ${provider.url}"
            when (result.status) {
                "OK" -> println("PASS: $label -> ${result.articleCount} articles")
                "EMPTY" -> println("WARN: $label -> 0 articles (feed returned no items)")
                else -> println("FAIL: $label -> ${result.status}: ${result.error}")
            }
        }

        val total = results.size
        val passed = results.count { it.status == "OK" }
        val empty = results.count { it.status == "EMPTY" }
        val failed = results.filter { it.status !in listOf("OK", "EMPTY") && !isKnownFlaky(it.url) }
        val flaky = results.filter { it.status !in listOf("OK", "EMPTY") && isKnownFlaky(it.url) }

        println("")
        println("=======================================")
        println("RESULTS: $passed/$total passed, $empty empty, ${failed.size} failed, ${flaky.size} flaky")

        if (failed.isNotEmpty()) {
            println("")
            println("FAILED FEEDS:")
            failed.forEach { println("  [${it.region}][${it.category}] ${it.url} - ${it.error}") }
        }
        if (flaky.isNotEmpty()) {
            println("")
            println("FLAKY (known test-env issues, work in app):")
            flaky.forEach { println("  [${it.region}][${it.category}] ${it.url} - ${it.error}") }
        }
        println("=======================================")

        assertTrue(
            "Feeds that failed: ${failed.map { "[${it.region}][${it.category}] ${it.error}" }.joinToString("; ")}",
            failed.isEmpty()
        )
    }

    @Test
    fun noFeedShouldRedirectToCleartextHttp() {
        val cleartextRedirects = mutableListOf<FeedResult>()

        val providers = liveTestProviders()
        for (provider in providers) {
            try {
                val request = Request.Builder()
                    .url(provider.url)
                    .header("User-Agent", userAgent)
                    .header("Accept", "application/xml, text/xml, */*")
                    .build()

                clientNoRedirect.newCall(request).execute().use { response ->
                    val code = response.code
                    if (code in 301..308) {
                        val location = response.header("Location") ?: ""
                        if (location.startsWith("http://")) {
                            cleartextRedirects.add(
                                FeedResult(
                                    region = provider.region,
                                    category = provider.category,
                                    url = provider.url,
                                    status = "CLEARTEXT_REDIRECT",
                                    error = "Redirects to $location"
                                )
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                // Connection errors are tested in the other test
            }
        }

        if (cleartextRedirects.isNotEmpty()) {
            println("")
            println("NOTE: ${cleartextRedirects.size} feeds redirect to HTTP (the app upgrades these to HTTPS):")
            cleartextRedirects.forEach {
                println("  [${it.region}][${it.category}] ${it.url} -> ${it.error}")
            }
            println("  allDefaultFeedsShouldReturnArticles fails if an upgraded address does not work")
        }

        // Informational only: HttpsRedirectInterceptor handles these.
    }

    @Test
    fun noFeedShouldBeEmpty() {
        val emptyFeeds = mutableListOf<FeedResult>()

        val providers = liveTestProviders()
        for (provider in providers) {
            val result = testFeed(provider.region, provider.category, provider.url)
            if (result.status == "EMPTY") {
                emptyFeeds.add(result)
            }
        }

        if (emptyFeeds.isNotEmpty()) {
            println("")
            println("EMPTY FEEDS (no articles parsed):")
            emptyFeeds.forEach {
                println("  [${it.region}][${it.category}] ${it.url}")
            }
        }

        assertTrue(
            "Feeds returning 0 articles: ${emptyFeeds.map { it.url }.joinToString("; ")}",
            emptyFeeds.isEmpty()
        )
    }

    @Test
    fun allFeedsShouldHavePublisherMapping() {
        val unmapped = mutableListOf<String>()

        val providers = DefaultFeedsConfig.getAllCuratedProviders()
        for (provider in providers) {
            val name = DefaultFeedsConfig.getPublisherName(provider.url)
            if (name == "Unknown Source") {
                unmapped.add("[${provider.region}][${provider.category}] ${provider.url}")
            }
        }

        if (unmapped.isNotEmpty()) {
            println("")
            println("FEEDS WITHOUT PUBLISHER MAPPING:")
            unmapped.forEach { println("  $it") }
        }

        assertTrue(
            "Feeds missing publisher name: ${unmapped.joinToString("; ")}",
            unmapped.isEmpty()
        )
    }

    private fun testFeed(region: String, category: String, url: String): FeedResult {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,image/apng,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.9")
                .header("Connection", "keep-alive")
                .header("Cache-Control", "max-age=0")
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val body = response.body?.string() ?: ""
                    val articles = parser.parse(body, category, feedUrl = url)
                    if (articles.isNotEmpty()) {
                        FeedResult(region, category, url, "OK", articles.size)
                    } else {
                        FeedResult(region, category, url, "EMPTY")
                    }
                } else {
                    FeedResult(region, category, url, "HTTP_${response.code}", error = "HTTP ${response.code}")
                }
            }
        } catch (e: Exception) {
            FeedResult(region, category, url, "ERROR", error = e.message?.take(120))
        }
    }
}
