package uk.sume.streamfolio.data.network

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jsoup.Jsoup
import uk.sume.streamfolio.data.local.AppDatabase
import uk.sume.streamfolio.data.local.PreferencesHelper
import uk.sume.streamfolio.data.model.Article
import uk.sume.streamfolio.data.model.ArticleBookmarkListCrossRef
import uk.sume.streamfolio.data.model.BookmarkList
import uk.sume.streamfolio.data.model.CustomFeed
import uk.sume.streamfolio.util.UrlSecurityValidator
import java.util.concurrent.TimeUnit

class NewsRepository(private val context: Context) {
    companion object {
        /** Category of an article opened from a shared link; no feed screen lists it. */
        const val SHARED_CATEGORY = "SHARED"
        private const val THUMBNAIL_RESOLUTION_BATCH_SIZE = 40
        private const val STRAITS_TIMES_THUMBNAIL_RETRY_BATCH_SIZE = 30

        // Shared across NewsRepository instances (UI, worker, widget) so the remote source list is
        // checked by one caller at a time.
        private val sourceConfigMutex = Mutex()

        // Serialises link-only feed fetches across all NewsRepository instances (UI, worker, widget) so
        // two refreshes starting together cannot both pass the 30-minute check and hit the publisher twice.
        private val linkOnlyFetchLock = Any()
    }

    private val db = AppDatabase.getDatabase(context)
    private val articleDao = db.articleDao()
    private val customFeedDao = db.customFeedDao()
    private val bookmarkListDao = db.bookmarkListDao()
    private val prefs = PreferencesHelper(context)
    private val parser = RssParser()
    private val aiSummaryHelper by lazy { AiHelperFactory.createSummaryHelper(context) }
    private val linkOnlyState = LinkOnlyStateStore(context)

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .addInterceptor(ResponseSizeLimitInterceptor(ResponseSizeLimitInterceptor.MAX_TEXT_BYTES))
        .addInterceptor(
            UserAgentFallbackInterceptor(
                UserAgentFallbackInterceptor.appUserAgent(
                    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
                )
            )
        )
        // Network interceptor + DNS filter so redirect targets and rebinding are checked too.
        .dns(SsrfSafeDns())
        .addNetworkInterceptor(SsrfProtectionInterceptor())
        .addNetworkInterceptor(HttpsRedirectInterceptor())
        .build()

    private val userAgent = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

    private fun buildBrowserRequest(url: String): Request {
        return Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,image/apng,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Connection", "keep-alive")
            .header("Cache-Control", "max-age=0")
            .build()
    }

    /**
     * Redacts a URL to scheme+host for safer logging. Avoids leaking tokens,
     * query parameters or full paths in logcat.
     */
    private fun safeHost(url: String): String {
        return UrlSecurityValidator.normalizeUrl(url)?.toHttpUrlOrNull()?.host ?: "[invalid]"
    }

    /** Identifies StreamFolio to publishers of link-only feeds so they can recognise (or block) the traffic. */
    private val linkOnlyUserAgent: String by lazy {
        val version = try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        } catch (_: Exception) {
            null
        } ?: "unknown"
        "StreamFolio/$version (Android feed reader; headline-and-link only)"
    }

    /**
     * Downloads the remote source list (a static JSON file in the project repo) and applies it:
     * link-only sources that are missing or disabled are no longer fetched and their cached
     * articles are deleted from this device. Called at the start of every feed refresh (foreground,
     * background sync and widget), before any link-only feed is fetched. A download validated within
     * [SourceConfig.FRESHNESS_MS] is reused, only to coalesce a burst of refreshes into one download.
     * If the file cannot be fetched or parsed, it is not validated, and link-only fetching stays
     * suspended (see [LinkOnlyStateStore.mayFetch]) until a fresh list is validated.
     */
    suspend fun refreshSourceConfigIfDue(force: Boolean = false) = withContext(Dispatchers.IO) {
        sourceConfigMutex.withLock {
            val now = System.currentTimeMillis()
            val last = linkOnlyState.configCheckedAt
            if (!force && last != 0L && now >= last && now - last < SourceConfig.FRESHNESS_MS) {
                return@withLock
            }
            try {
                val request = Request.Builder()
                    .url(SourceConfig.URL)
                    .header("User-Agent", linkOnlyUserAgent)
                    .header("Cache-Control", "no-cache")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.w("NewsRepository", "Source list unavailable (HTTP ${response.code}); link-only fetching suspended until it is validated")
                        return@withLock
                    }
                    val enabled = SourceConfig.parseEnabledIds(response.body?.string().orEmpty())
                    if (enabled == null) {
                        Log.w("NewsRepository", "Source list unreadable; link-only fetching suspended until it is validated")
                        return@withLock
                    }
                    linkOnlyState.enabledIds = enabled
                    linkOnlyState.configCheckedAt = now
                    for (source in LinkOnlySources.all) {
                        if (!enabled.contains(source.id)) {
                            purgeLinkOnlySource(source)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w("NewsRepository", "Could not refresh source list; link-only fetching suspended until it is validated", e)
            }
        }
    }

    /** Stops fetching [source] and removes everything cached from it on this device. */
    private suspend fun purgeLinkOnlySource(source: LinkOnlySource) {
        for (pattern in LinkOnlySources.likePatterns(source)) {
            bookmarkListDao.deleteCrossRefsMatching(pattern)
            articleDao.deleteArticlesMatching(pattern)
        }
        linkOnlyState.clearFeedState()
    }

    /**
     * Fetches a feed document. Returns null when the feed must not be (re)fetched right now or
     * has not changed. Link-only feeds are only fetched while the remote list enables them, at
     * most once per 30 minutes per device, with conditional requests and a StreamFolio User-Agent.
     */
    private fun fetchFeedXml(url: String): String? {
        if (LinkOnlySources.isLinkOnlyUrl(url)) return fetchLinkOnlyFeedXml(url)
        client.newCall(buildBrowserRequest(url)).execute().use { response ->
            return if (response.isSuccessful) response.body?.string() ?: "" else null
        }
    }

    private fun fetchLinkOnlyFeedXml(url: String): String? =
        synchronized(linkOnlyFetchLock) { fetchLinkOnlyFeedXmlLocked(url) }

    private fun fetchLinkOnlyFeedXmlLocked(url: String): String? {
        val now = System.currentTimeMillis()
        // Only with a source list validated just now that enables this source.
        if (!linkOnlyState.mayFetch(url, now)) return null
        val nextAllowed = linkOnlyState.nextFetchAt(url)
        if (now < nextAllowed && nextAllowed - now <= LinkOnlyFetchPolicy.MAX_WAIT_MS) return null

        val requestBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", linkOnlyUserAgent)
            .header("Accept", "application/rss+xml, application/atom+xml, application/xml;q=0.9, text/xml;q=0.8")
        linkOnlyState.etag(url)?.let { requestBuilder.header("If-None-Match", it) }
        linkOnlyState.lastModified(url)?.let { requestBuilder.header("If-Modified-Since", it) }

        client.newCall(requestBuilder.build()).execute().use { response ->
            val cacheControl = response.header("Cache-Control")
            when {
                response.code == 304 -> {
                    linkOnlyState.setNextFetchAt(url, LinkOnlyFetchPolicy.nextFetchAfterNotModified(now, cacheControl, linkOnlyState.ttlMs(url)))
                    return null
                }
                response.code == 429 || response.code == 503 -> {
                    linkOnlyState.setNextFetchAt(url, LinkOnlyFetchPolicy.nextFetchAfterBackoff(now, response.header("Retry-After")))
                    return null
                }
                response.code == 404 || response.code == 410 -> {
                    linkOnlyState.setNextFetchAt(url, LinkOnlyFetchPolicy.nextFetchAfterGone(now))
                    return null
                }
                !response.isSuccessful -> {
                    linkOnlyState.setNextFetchAt(url, LinkOnlyFetchPolicy.nextFetchAfterFailure(now))
                    return null
                }
            }
            val xml = response.body?.string() ?: ""
            linkOnlyState.saveValidators(url, response.header("ETag"), response.header("Last-Modified"))
            val ttlMs = LinkOnlyFetchPolicy.parseTtlMs(xml)
            linkOnlyState.setTtlMs(url, ttlMs)
            linkOnlyState.setNextFetchAt(url, LinkOnlyFetchPolicy.nextFetchAfterSuccess(now, cacheControl, ttlMs))
            return xml
        }
    }

    // Fetch Default Curated RSS Feeds
    suspend fun fetchDefaultFeeds(
        category: String,
        language: String,
        region: String,
        disabledFeedUrls: Set<String> = emptySet(),
        enabledCrossRegionFeeds: Set<String> = emptySet()
    ) = withContext(Dispatchers.IO) {
        refreshSourceConfigIfDue()
        val feedUrls = DefaultFeedsConfig.getFeedsFor(region, category, disabledFeedUrls, enabledCrossRegionFeeds)
        val allArticles = mutableListOf<Article>()

        val jobs = feedUrls.map { url ->
            async {
                val feedArticles = mutableListOf<Article>()
                try {
                    fetchFeedXml(url)?.let { xml ->
                        val parsed = parser.parse(xml, category, feedUrl = url)
                        feedArticles.addAll(parsed)
                    }
                } catch (e: Exception) {
                    Log.e("NewsRepository", "Error fetching default feed: ${safeHost(url)}", e)
                }
                feedArticles
            }
        }
        
        val results = jobs.awaitAll()
        for (list in results) {
            allArticles.addAll(list)
        }
        
        insertAndPruneArticles(allArticles, category)
        triggerThumbnailResolution(allArticles)
        triggerStraitsTimesThumbnailRetry(category, allArticles)
        triggerArticleBodyPreScrape(allArticles)
        triggerArticleTagging(allArticles)
    }

    // Fetch multiple Custom RSS Feeds for a single category/tab in parallel
    suspend fun fetchCustomFeeds(feeds: List<CustomFeed>, category: String) = withContext(Dispatchers.IO) {
        refreshSourceConfigIfDue()
        val allArticles = mutableListOf<Article>()
        val jobs = feeds.map { feed ->
            async {
                val feedArticles = mutableListOf<Article>()
                try {
                    val url = UrlSecurityValidator.sanitizeUrl(feed.url, requireHttps = true)
                    if (url == null) {
                        Log.w("NewsRepository", "Rejected unsafe custom feed URL: ${safeHost(feed.url)}")
                        return@async feedArticles
                    }

                    fetchFeedXml(url)?.let { xml ->
                        val parsed = if (parser.isOpml(xml)) {
                            val urls = parser.parseOpmlUrls(xml)
                            val aggregated = mutableListOf<Article>()
                            for (childUrl in urls) {
                                try {
                                    val formattedChildUrl = UrlSecurityValidator.sanitizeUrl(childUrl, requireHttps = true)
                                    if (formattedChildUrl == null) {
                                        Log.w("NewsRepository", "Rejected unsafe OPML child feed URL: ${safeHost(childUrl)}")
                                        continue
                                    }
                                    fetchFeedXml(formattedChildUrl)?.let { childXml ->
                                        val childArticles = parser.parse(childXml, feed.category, feed.id, feedUrl = formattedChildUrl, customFeedTitle = feed.title)
                                        aggregated.addAll(childArticles)
                                    }
                                } catch (childEx: Exception) {
                                    Log.e("NewsRepository", "Error fetching OPML child feed: ${safeHost(childUrl)}", childEx)
                                }
                            }
                            aggregated
                        } else {
                            parser.parse(xml, feed.category, feed.id, feedUrl = url, customFeedTitle = feed.title)
                        }
                        feedArticles.addAll(parsed)
                    }
                } catch (e: Exception) {
                    Log.e("NewsRepository", "Error fetching custom feed: ${safeHost(feed.url)}", e)
                }
                feedArticles
            }
        }
        val results = jobs.awaitAll()
        for (list in results) {
            allArticles.addAll(list)
        }
        
        insertAndPruneArticles(allArticles, category)
        triggerThumbnailResolution(allArticles)
        triggerStraitsTimesThumbnailRetry(category, allArticles)
        triggerArticleBodyPreScrape(allArticles)
        triggerArticleTagging(allArticles)
    }

    private suspend fun insertAndPruneArticles(allArticles: List<Article>, category: String) {
        val groupedArticles = assignGroupIds(allArticles, category)
        articleDao.insertOrUpdateArticles(groupedArticles)
        val historyDays = prefs.cacheHistoryDays
        if (historyDays < 36500) {
            val cal = java.util.Calendar.getInstance()
            cal.add(java.util.Calendar.DAY_OF_YEAR, -historyDays)
            val sdf = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }
            val expiryDate = sdf.format(cal.time)
            articleDao.pruneOldArticles(expiryDate)
        }
    }

    // Search news online by querying active default and custom feeds, and filtering results locally
    suspend fun searchNewsOnline(
        query: String,
        language: String,
        region: String,
        category: String = "SEARCH",
        activeCategories: Set<String>,
        customFeeds: List<CustomFeed>,
        disabledFeedUrls: Set<String> = emptySet(),
        enabledCrossRegionFeeds: Set<String> = emptySet()
    ) = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext
        val allArticles = mutableListOf<Article>()
        val urlsToSearch = mutableListOf<Pair<String, String>>()
        
        for (cat in activeCategories) {
            val feeds = DefaultFeedsConfig.getFeedsFor(region, cat, disabledFeedUrls, enabledCrossRegionFeeds)
            for (url in feeds) {
                urlsToSearch.add(Pair(url, cat))
            }
        }
        
        for (feed in customFeeds) {
            UrlSecurityValidator.sanitizeUrl(feed.url, requireHttps = true)?.let { safeUrl ->
                urlsToSearch.add(Pair(safeUrl, feed.category))
            } ?: Log.w("NewsRepository", "Rejected unsafe custom feed URL in search: ${safeHost(feed.url)}")
        }

        val distinctUrls = urlsToSearch.distinctBy { it.first }
        val jobs = distinctUrls.map { (url, cat) ->
            async {
                val matchingArticles = mutableListOf<Article>()
                try {
                    val formattedUrl = UrlSecurityValidator.sanitizeUrl(url, requireHttps = true)
                    if (formattedUrl == null) {
                        Log.w("NewsRepository", "Rejected unsafe search URL: ${safeHost(url)}")
                        return@async matchingArticles
                    }
                    // Link-only sources are never fetched on demand: a search must not bypass their
                    // per-device fetch limit. Their cached headlines are found by the local search.
                    if (LinkOnlySources.isLinkOnlyUrl(formattedUrl)) return@async matchingArticles
                    val request = buildBrowserRequest(formattedUrl)
                    client.newCall(request).execute().use { response ->
                        if (response.isSuccessful) {
                            val xml = response.body?.string() ?: ""
                            val parsed = if (parser.isOpml(xml)) {
                                val childUrls = parser.parseOpmlUrls(xml)
                                val aggregated = mutableListOf<Article>()
                                for (childUrl in childUrls) {
                                    try {
                                        val fc = UrlSecurityValidator.sanitizeUrl(childUrl, requireHttps = true)
                                        if (fc == null) {
                                            Log.w("NewsRepository", "Rejected unsafe OPML child URL in search: ${safeHost(childUrl)}")
                                            continue
                                        }
                                        if (LinkOnlySources.isLinkOnlyUrl(fc)) continue
                                        val childReq = buildBrowserRequest(fc)
                                        client.newCall(childReq).execute().use { childResp ->
                                            if (childResp.isSuccessful) {
                                                val childXml = childResp.body?.string() ?: ""
                                                val childParsed = parser.parse(childXml, cat, feedUrl = fc)
                                                aggregated.addAll(childParsed)
                                            }
                                        }
                                    } catch (ex: Exception) {
                                        // Ignore child failures
                                    }
                                }
                                aggregated
                            } else {
                                parser.parse(xml, cat, feedUrl = formattedUrl)
                            }

                            val cleanQuery = query.replace("\"", "").trim()
                            val filtered = parsed.filter {
                                if (cleanQuery.length <= 3) {
                                    val pattern = Regex("\\b" + Regex.escape(cleanQuery) + "\\b", RegexOption.IGNORE_CASE)
                                    pattern.containsMatchIn(it.title) || 
                                    pattern.containsMatchIn(it.description) ||
                                    pattern.containsMatchIn(it.sourceName)
                                } else {
                                    val lq = cleanQuery.lowercase()
                                    it.title.lowercase().contains(lq) || 
                                    it.description.lowercase().contains(lq) ||
                                    it.sourceName.lowercase().contains(lq)
                                }
                            }
                            matchingArticles.addAll(filtered)
                        }
                    }
                } catch (e: Exception) {
                    Log.e("NewsRepository", "Error searching feed: ${safeHost(url)}", e)
                }
                matchingArticles
            }
        }
        
        val results = jobs.awaitAll()
        for (list in results) {
            allArticles.addAll(list)
        }
        
        articleDao.clearNonBookmarkedArticlesByCategory(category)
        articleDao.insertOrUpdateArticles(allArticles)
        triggerThumbnailResolution(allArticles)
        triggerArticleBodyPreScrape(allArticles)
    }

    private fun isGibberishOrPromo(line: String): Boolean {
        val lower = line.lowercase()
        val blacklistedKeywords = listOf(
            "subscribe", "subscription", "sign up", "sign-up", "register for free",
            "read more", "related story:", "related article:", "download the app",
            "follow us", "join our channel", "telegram", "whatsapp", "newsletter",
            "copyright", "all rights reserved", "sph media", "terms of use", "privacy policy",
            "advertisement", "ad blocker", "cookies help us", "enable javascript",
            "you do not have an active", "please log in", "already a subscriber",
            "read also:", "photo:", "image:", "source:", "follow us on", "read the full",
            "get a subscription", "this story is for", "all rights reserved"
        )
        
        for (keyword in blacklistedKeywords) {
            if (lower.contains(keyword)) {
                return true
            }
        }
        
        if (line.length < 25) {
            return true
        }
        
        return false
    }

    // Resolve thumbnails asynchronously for a list of articles in parallel
    private suspend fun triggerThumbnailResolution(articles: List<Article>) {
        withContext(Dispatchers.IO) {
            articles
                .filter { it.thumbnailUrl.isNullOrBlank() && !LinkOnlySources.isLinkOnlyArticle(it) }
                .take(THUMBNAIL_RESOLUTION_BATCH_SIZE)
                .forEach { article ->
                    launch {
                        resolveThumbnail(article.link)
                    }
                }
        }
    }

    private fun isStraitsTimesArticle(article: Article): Boolean {
        return article.sourceName.contains("Straits Times", ignoreCase = true) ||
            article.sourceUrl.contains("straitstimes.com", ignoreCase = true) ||
            article.link.contains("straitstimes.com", ignoreCase = true)
    }

    private suspend fun triggerStraitsTimesFreshArticleRetry(fetchedArticles: List<Article>) {
        withContext(Dispatchers.IO) {
            fetchedArticles
                .filter { isStraitsTimesArticle(it) && it.thumbnailUrl.isNullOrBlank() }
                .take(STRAITS_TIMES_THUMBNAIL_RETRY_BATCH_SIZE)
                .forEach { article ->
                    launch {
                        resolveThumbnail(article.link)
                    }
            }
        }
    }

    private suspend fun triggerStraitsTimesThumbnailRetry(category: String, fetchedArticles: List<Article>) {
        val hasStraitsTimesInRefresh = fetchedArticles.any { article -> isStraitsTimesArticle(article) }
        if (!hasStraitsTimesInRefresh) return

        triggerStraitsTimesFreshArticleRetry(fetchedArticles)

        withContext(Dispatchers.IO) {
            val retryCandidates = articleDao.getStraitsTimesArticlesNeedingThumbnailRetry(
                category,
                STRAITS_TIMES_THUMBNAIL_RETRY_BATCH_SIZE
            )
            retryCandidates.forEach { article ->
                launch {
                    resolveThumbnail(article.link)
                }
            }
        }
    }

    // Pre-scrape full text for the top 10 articles in parallel in the background
    private suspend fun triggerArticleBodyPreScrape(articles: List<Article>) {
        withContext(Dispatchers.IO) {
            articles.filter { !LinkOnlySources.isLinkOnlyArticle(it) }.take(10).forEach { article ->
                val existing = articleDao.getArticleByLink(article.link)
                if (existing == null || existing.fullText == null) {
                    launch {
                        try {
                            val body = fetchArticleBody(article.link)
                            if (body.isNotBlank() && !body.startsWith("Failed to load") && !body.startsWith("Unable to parse")) {
                                articleDao.updateFullText(article.link, body)
                            }
                        } catch (e: Exception) {
                            Log.e("NewsRepository", "Failed pre-scraping for article: ${safeHost(article.link)}", e)
                        }
                    }
                }
            }
        }
    }

    private suspend fun triggerArticleTagging(articles: List<Article>) {
        if (!prefs.isAiEnabled || !prefs.isSmartTagsEnabled) return
        withContext(Dispatchers.IO) {
            val untagged = articleDao.getArticlesWithoutTags(20)
            if (untagged.isEmpty()) return@withContext

            untagged.forEach { article ->
                launch {
                    try {
                        var aiSummary = ""
                        try {
                            val helper = aiSummaryHelper
                            // No generated summaries for link-only sources; keyword tags only.
                            if (helper != null && !LinkOnlySources.isLinkOnlyArticle(article)) {
                                val status = helper.checkFeatureStatus()
                                if (status != 0 && status != 1 && status != 2) {
                                    aiSummary = helper.summarizeText(article.title + "\n" + article.description)
                                }
                            }
                        } catch (e: Throwable) {
                            Log.d("NewsRepository", "Nano summarizer unavailable for tagging. Using text-parsing fallback.")
                        }

                        val tags = extractTagsFromContent(article.title, article.description, aiSummary, article.category ?: "")
                        if (tags.isNotBlank()) {
                            articleDao.updateTags(article.link, tags)
                        } else {
                            articleDao.updateTags(article.link, "")
                        }
                    } catch (e: Exception) {
                        Log.e("NewsRepository", "Failed tagging for article: ${safeHost(article.link)}", e)
                    }
                }
            }
        }
    }

    private fun extractTagsFromContent(title: String, description: String, aiSummary: String, category: String): String {
        val content = "$title $description $aiSummary".lowercase()
        val tags = mutableSetOf<String>()

        val keywordToTagMap = mapOf(
            "artificial intelligence" to "#AI",
            "chatgpt" to "#AI",
            "machine learning" to "#AI",
            "gemini" to "#AI",
            "deep learning" to "#AI",
            "neural network" to "#AI",
            "inflation" to "#Inflation",
            "interest rate" to "#Inflation",
            "federal reserve" to "#Inflation",
            "cpi" to "#Inflation",
            "economy" to "#Economy",
            "recession" to "#Economy",
            "gdp" to "#Economy",
            "stock market" to "#Markets",
            "nasdaq" to "#Markets",
            "s&p 500" to "#Markets",
            "dow jones" to "#Markets",
            "wall street" to "#Markets",
            "investing" to "#Markets",
            "market cap" to "#Markets",
            "shares slide" to "#Markets",
            "shares rally" to "#Markets",
            "bond market" to "#Markets",
            "football" to "#Sports",
            "soccer" to "#Sports",
            "basketball" to "#Sports",
            "nba" to "#Sports",
            "world cup" to "#Sports",
            "olympics" to "#Sports",
            "super bowl" to "#Sports",
            "championship" to "#Sports",
            "bitcoin" to "#Crypto",
            "ethereum" to "#Crypto",
            "cryptocurrency" to "#Crypto",
            "crypto" to "#Crypto",
            "blockchain" to "#Crypto",
            "presidential election" to "#Politics",
            "senate" to "#Politics",
            "political party" to "#Politics",
            "parliament" to "#Politics",
            "legislature" to "#Politics",
            "white house" to "#Politics",
            "capitol hill" to "#Politics",
            "congress" to "#Politics",
            "democrat" to "#Politics",
            "republican" to "#Politics",
            "climate change" to "#Climate",
            "global warming" to "#Climate",
            "greenhouse gas" to "#Climate",
            "greenhouse gases" to "#Climate",
            "carbon emissions" to "#Climate",
            "renewable energy" to "#Climate",
            "cancer" to "#Health",
            "fda" to "#Health",
            "vaccine" to "#Health",
            "medicine" to "#Health",
            "disease" to "#Health",
            "covid" to "#Health",
            "virus" to "#Health",
            "outer space" to "#Space",
            "astronomy" to "#Space",
            "orbit" to "#Space",
            "rocket launch" to "#Space",
            "nasa" to "#Space",
            "spacex" to "#Space",
            "mars rover" to "#Space",
            "space station" to "#Space",
            "entertainment" to "#Entertainment",
            "movie" to "#Entertainment",
            "music" to "#Entertainment",
            "hollywood" to "#Entertainment",
            "actor" to "#Entertainment",
            "singer" to "#Entertainment",
            "concert" to "#Entertainment",
            "film" to "#Entertainment",
            "technology" to "#Tech",
            "software" to "#Tech",
            "hardware" to "#Tech",
            "gadget" to "#Tech",
            "smartphone" to "#Tech",
            "apple" to "#Tech",
            "google" to "#Tech",
            "microsoft" to "#Tech",
            "science" to "#Science",
            "physics" to "#Science",
            "biology" to "#Science",
            "chemistry" to "#Science",
            "research" to "#Science",
            "business" to "#Business",
            "company" to "#Business",
            "revenue" to "#Business",
            "startup" to "#Business",
            "ceo" to "#Business",
            "china" to "#World",
            "russia" to "#World",
            "europe" to "#World",
            "ukraine" to "#World",
            "middle east" to "#World",
            "nato" to "#World",
            "global" to "#World",
            "military" to "#Defense",
            "defense" to "#Defense",
            "army" to "#Defense",
            "war" to "#Defense",
            "missile" to "#Defense",
            "travel" to "#Travel",
            "tourism" to "#Travel",
            "flight" to "#Travel",
            "hotel" to "#Travel",
            "fashion" to "#Lifestyle",
            "wellness" to "#Lifestyle",
            "fitness" to "#Lifestyle",
            "electric vehicle" to "#Automotive",
            "electric vehicles" to "#Automotive",
            "tesla" to "#Automotive",
            "autonomous driving" to "#Automotive",
            "concept car" to "#Automotive",
            "automaker" to "#Automotive",
            "automakers" to "#Automotive",
            "electric cars" to "#Automotive",
            "hybrid vehicles" to "#Automotive",
            "supercar" to "#Automotive",
            "supercars" to "#Automotive",
            "auto industry" to "#Automotive",
            "car manufacturer" to "#Automotive",
            "car manufacturers" to "#Automotive",
            "ev charging" to "#Automotive"
        )

        for ((keyword, tag) in keywordToTagMap) {
            if (content.contains(keyword)) {
                tags.add(tag)
            }
        }

        // If no high-level keywords match, fallback to category mapping so every story is groupable
        if (tags.isEmpty() && category.isNotBlank()) {
            val categoryTagMap = mapOf(
                "top stories" to "#TopStories",
                "world" to "#World",
                "business" to "#Business",
                "technology" to "#Tech",
                "science" to "#Science",
                "sports" to "#Sports",
                "health" to "#Health",
                "entertainment" to "#Entertainment"
            )
            val normalizedCat = category.lowercase().trim()
            val fallbackTag = categoryTagMap[normalizedCat] ?: "#${category.replace(Regex("\\s+"), "")}"
            tags.add(fallbackTag)
        }

        return tags.take(4).joinToString(", ")
    }

    suspend fun getArticleByLink(link: String): Article? = articleDao.getArticleByLink(link)

    suspend fun getArticlesByGroupId(groupId: String, excludeLink: String): List<Article> =
        withContext(Dispatchers.IO) { articleDao.getArticlesByGroupIdSync(groupId, excludeLink) }

    suspend fun resolveThumbnailIfNeeded(link: String) = withContext(Dispatchers.IO) {
        val article = articleDao.getArticleByLink(link) ?: return@withContext
        if (article.thumbnailUrl.isNullOrBlank() || article.thumbnailUrl == "failed") {
            resolveThumbnail(link)
        }
    }

    suspend fun insertArticle(article: Article) = withContext(Dispatchers.IO) {
        articleDao.insertOrUpdateArticles(listOf(article))
    }

    suspend fun updateFullText(link: String, fullText: String?) = articleDao.updateFullText(link, fullText)

    fun resolveGoogleNewsUrl(googleUrl: String): String {
        try {
            if (!googleUrl.startsWith("https://news.google.com/")) {
                return googleUrl
            }
            if (!UrlSecurityValidator.isUrlSafe(googleUrl, requireHttps = true)) {
                return googleUrl
            }

            // Extract the base64 identifier from path
            val uri = java.net.URI(googleUrl)
            val pathParts = uri.path.split("/").filter { it.isNotEmpty() }
            if (pathParts.size < 2) return googleUrl
            val base64Str = pathParts.last()

            // Connect to article redirect page to get parameters
            val redirectRequest = buildBrowserRequest(googleUrl)
            client.newCall(redirectRequest).execute().use { redirectResponse ->
                if (!redirectResponse.isSuccessful) return googleUrl
                val html = redirectResponse.body?.string() ?: return googleUrl
                val redirectDoc = Jsoup.parse(html, googleUrl)

                val element = redirectDoc.select("[data-n-a-sg]").firstOrNull() ?: return googleUrl
                val signature = element.attr("data-n-a-sg")
                val timestamp = element.attr("data-n-a-ts")

                // Construct payload for batchexecute
                val payload = """[[["Fbv4je","[\"garturlreq\",[[\"X\",\"X\",[\"X\",\"X\"],null,null,1,1,\"US:en\",null,1,null,null,null,null,null,0,1],\"X\",\"X\",1,[1,1,1],1,1,null,0,0,null,0],\"$base64Str\",$timestamp,\"$signature\"]",null,"generic"]]]"""

                // Send batchexecute POST request
                val postBody = FormBody.Builder()
                    .add("f.req", payload)
                    .build()
                val postRequest = Request.Builder()
                    .url("https://news.google.com/_/DotsSplashUi/data/batchexecute")
                    .post(postBody)
                    .header("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8")
                    .header("User-Agent", userAgent)
                    .build()

                client.newCall(postRequest).execute().use { postResponse ->
                    if (!postResponse.isSuccessful) return googleUrl
                    val responseBody = postResponse.body?.string() ?: return googleUrl
                    val match = Regex("""https://[^"\\ ]+""").find(responseBody)
                    val resolved = match?.value ?: return googleUrl
                    return UrlSecurityValidator.normalizeToHttps(resolved) ?: googleUrl
                }
            }
        } catch (e: Exception) {
            Log.e("NewsRepository", "Failed to resolve Google News URL: ${safeHost(googleUrl)}", e)
            return googleUrl
        }
    }

    // Scraping metadata for og:image
    suspend fun resolveThumbnail(articleLink: String) = withContext(Dispatchers.IO) {
        // Link-only sources: never fetch their pages or images.
        if (LinkOnlySources.isLinkOnlyUrl(articleLink)) return@withContext
        try {
            val realUrl = resolveGoogleNewsUrl(articleLink)

            if (realUrl == articleLink && articleLink.startsWith("https://news.google.com/")) {
                // If resolving failed, store "failed" to prevent infinite loops
                articleDao.updateThumbnailUrl(articleLink, "failed")
                return@withContext
            }

            val safeUrl = UrlSecurityValidator.normalizeToHttps(realUrl)
            if (safeUrl == null) {
                articleDao.updateThumbnailUrl(articleLink, "failed")
                return@withContext
            }

            // Second step: Connect to actual article source page with browser-like headers
            val request = buildBrowserRequest(safeUrl)
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    articleDao.updateThumbnailUrl(articleLink, "failed")
                    return@withContext
                }
                val html = response.body?.string() ?: ""
                val doc = Jsoup.parse(html, safeUrl)

                var imageUrl = doc.select("meta[property=og:image]").attr("content")
                if (imageUrl.isBlank()) {
                    imageUrl = doc.select("meta[name=twitter:image]").attr("content")
                }
                if (imageUrl.isBlank()) {
                    imageUrl = extractImageFromStructuredData(doc.html())
                }
                if (imageUrl.isBlank()) {
                    // Fallback to first large image in article if meta tags are missing
                    imageUrl = doc.select("article img, main img").firstOrNull()?.attr("abs:src") ?: ""
                }

                // Exclude Google News logo/branding placeholders
                if (imageUrl.contains("googleusercontent.com") ||
                    imageUrl.contains("gstatic.com") ||
                    imageUrl.contains("google.com")) {
                    imageUrl = ""
                }

                // Upgrade to HTTPS and validate before storing
                val safeImageUrl = imageUrl.takeIf { it.isNotBlank() }
                    ?.let { UrlSecurityValidator.normalizeToHttps(it) }

                if (!safeImageUrl.isNullOrBlank()) {
                    articleDao.updateThumbnailUrl(articleLink, safeImageUrl)
                } else {
                    // Store empty string to indicate resolution failed, preventing infinite scraper retries
                    articleDao.updateThumbnailUrl(articleLink, "failed")
                }
            }
        } catch (e: Exception) {
            Log.e("NewsRepository", "Failed resolving thumbnail for article: ${safeHost(articleLink)}", e)
            articleDao.updateThumbnailUrl(articleLink, "failed")
        }
    }

    private fun extractImageFromStructuredData(html: String): String {
        val patterns = listOf(
            Regex(""""image"\s*:\s*\{[\s\S]*?"url"\s*:\s*"([^"]+)"""),
            Regex("""\\"image\\"\s*:\s*\{[\s\S]*?\\"url\\"\s*:\s*\\"([^\\]+)\\"""),
            Regex("""https://cassette\.sphdigital\.com\.sg/image/[^"\\\s<]+""")
        )

        for (pattern in patterns) {
            val match = pattern.find(html) ?: continue
            val value = match.groups[1]?.value ?: match.value
            val normalized = value
                .replace("\\/", "/")
                .trim()
                .removeSuffix("\\")
            val safeUrl = UrlSecurityValidator.normalizeToHttps(normalized)
            if (safeUrl != null) {
                return safeUrl
            }
        }
        return ""
    }

    // Scrapes clean text for Reader mode and TTS player
    suspend fun fetchArticleBody(url: String): String = withContext(Dispatchers.IO) {
        // Link-only sources: article bodies are never fetched; readers open the original page.
        if (LinkOnlySources.isLinkOnlyUrl(url)) {
            return@withContext "Unable to parse article text. Please open in WebView to read the full story."
        }
        try {
            val realUrl = resolveGoogleNewsUrl(url)
            val safeUrl = UrlSecurityValidator.normalizeToHttps(realUrl)
                ?: return@withContext "Failed to load article content due to an unsafe URL."

            val request = buildBrowserRequest(safeUrl)
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext "Unable to parse article text. Please open in WebView to read the full story."
                }
                val html = response.body?.string() ?: ""
                val doc = Jsoup.parse(html, safeUrl)

                // Try to extract readable article content by selecting paragraphs inside article/main or standard div blocks
                val paragraphs = doc.select("article p, main p, .post-content p, .article-content p, .story-body p")
                val rawText = if (paragraphs.isNotEmpty()) {
                    paragraphs.map { it.text().trim() }
                        .filter { it.isNotBlank() && !isGibberishOrPromo(it) }
                        .joinToString("\n\n")
                } else {
                    doc.select("p").map { it.text().trim() }
                        .filter { it.isNotBlank() && !isGibberishOrPromo(it) }
                        .joinToString("\n\n")
                }

                // Cleanup text (remove extremely short paragraphs or cookie prompts)
                val cleanText = rawText.lines()
                    .filter { it.length > 30 } // Filter out UI elements / share button lines
                    .joinToString("\n\n")

                if (cleanText.isNotBlank()) {
                    cleanText
                } else {
                    "Unable to parse article text. Please open in WebView to read the full story."
                }
            }
        } catch (e: Exception) {
            Log.e("NewsRepository", "Failed to fetch article body", e)
            "Failed to load article content due to a connection or formatting issue. Please use In-App WebView."
        }
    }

    /**
     * Scrapes a transient Article from an arbitrary article URL using the secure
     * OkHttp client. Used when the user opens a shared/deep-link URL that is not
     * in the database. Returns null if the URL is unsafe or scraping fails.
     */
    suspend fun scrapeTransientArticle(url: String): Article? = withContext(Dispatchers.IO) {
        if (LinkOnlySources.isLinkOnlyUrl(url)) return@withContext null
        try {
            val realUrl = resolveGoogleNewsUrl(url)
            val safeUrl = UrlSecurityValidator.normalizeToHttps(realUrl) ?: return@withContext null

            val request = buildBrowserRequest(safeUrl)
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val html = response.body?.string() ?: return@withContext null
                val doc = Jsoup.parse(html, safeUrl)

                val title = doc.select("h1").firstOrNull()?.text()?.trim()
                    ?: doc.title()
                    ?: "Article Details"
                // Label with the real domain: the page controls og:site_name and could claim to be
                // any publisher.
                val source = safeUrl.toHttpUrlOrNull()?.host?.removePrefix("www.") ?: "Web Article"
                val thumb = doc.select("meta[property=og:image]").attr("content").trim()
                val safeThumb = thumb.takeIf { it.isNotBlank() }?.let { UrlSecurityValidator.normalizeToHttps(it) }

                Article(
                    link = url,
                    title = title,
                    description = title,
                    pubDate = java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", java.util.Locale.US).format(java.util.Date()),
                    sourceName = source,
                    sourceUrl = realUrl,
                    // Not a feed category, so a saved shared article never appears among the news.
                    category = SHARED_CATEGORY,
                    thumbnailUrl = safeThumb,
                    isRead = true
                )
            }
        } catch (e: Exception) {
            Log.e("NewsRepository", "Failed to scrape transient article: ${safeHost(url)}", e)
            null
        }
    }

    // Database flow readers
    /**
     * A Room query Flow that throws (observed once in release 1.3.2: a row read back with a NULL
     * `link` from `getArticlesByCategory`) would otherwise reach the ViewModel's `stateIn` and kill
     * the process. Retry twice (a re-query normally succeeds), log, then fall back to an empty list.
     */
    private fun <T> Flow<List<T>>.resilientQuery(name: String): Flow<List<T>> =
        retryWhen { cause, attempt ->
            Log.e("NewsRepository", "Room query '$name' failed (attempt ${attempt + 1})", cause)
            if (attempt < 2) {
                delay(1_000)
                true
            } else {
                false
            }
        }.catch { emit(emptyList()) }

    fun getArticlesByCategory(category: String): Flow<List<Article>> = articleDao.getArticlesByCategory(category).resilientQuery("getArticlesByCategory")
    fun getBookmarkedArticles(): Flow<List<Article>> = articleDao.getBookmarkedArticles().resilientQuery("getBookmarkedArticles")
    fun searchArticlesLocal(query: String): Flow<List<Article>> = articleDao.searchArticles(query).resilientQuery("searchArticles")
    fun getAllArticles(): Flow<List<Article>> = articleDao.getAllArticles().resilientQuery("getAllArticles")
    fun getAllArticlesUnlimited(): Flow<List<Article>> = articleDao.getAllArticlesUnlimited().resilientQuery("getAllArticlesUnlimited")

    // Bookmark actions
    suspend fun toggleBookmark(articleLink: String, isBookmarked: Boolean) {
        if (!isBookmarked) {
            // Unbookmark: clear all list associations
            bookmarkListDao.deleteAllCrossRefsForArticle(articleLink)
            articleDao.updateBookmarkStatus(articleLink, false)
        } else {
            // Bookmark: add to default 'Saved' list (id = 1) if no list assigned yet
            var defaultList = bookmarkListDao.getDefaultList()
            if (defaultList == null) {
                val newId = bookmarkListDao.insertList(uk.sume.streamfolio.data.model.BookmarkList(name = "Saved", isDefault = true))
                defaultList = uk.sume.streamfolio.data.model.BookmarkList(id = newId, name = "Saved", isDefault = true)
            }
            bookmarkListDao.insertCrossRef(uk.sume.streamfolio.data.model.ArticleBookmarkListCrossRef(articleLink, defaultList.id))
            articleDao.updateBookmarkStatus(articleLink, true)
        }
    }

    suspend fun removeArticleFromList(articleLink: String, listId: Long) {
        bookmarkListDao.deleteCrossRef(articleLink, listId)
        val remainingListIds = bookmarkListDao.getListIdsForArticleSync(articleLink)
        if (remainingListIds.isEmpty()) {
            articleDao.updateBookmarkStatus(articleLink, false)
        }
    }

    // Bookmark List actions
    fun getAllBookmarkLists(): Flow<List<uk.sume.streamfolio.data.model.BookmarkList>> = bookmarkListDao.getAllLists()

    fun getArticlesForBookmarkList(listId: Long): Flow<List<Article>> = bookmarkListDao.getArticlesForList(listId)

    fun getListIdsForArticle(articleLink: String): Flow<List<Long>> = bookmarkListDao.getListIdsForArticle(articleLink)

    suspend fun getListIdsForArticleSync(articleLink: String): List<Long> = bookmarkListDao.getListIdsForArticleSync(articleLink)

    fun getArticleCountForList(listId: Long): Flow<Int> = bookmarkListDao.getArticleCountForList(listId)

    fun getPreviewThumbnailForList(listId: Long): Flow<String?> = bookmarkListDao.getPreviewThumbnailForList(listId)

    suspend fun createBookmarkList(name: String): Long {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return -1L
        val list = uk.sume.streamfolio.data.model.BookmarkList(name = trimmed)
        return bookmarkListDao.insertList(list)
    }

    suspend fun saveArticleToLists(articleLink: String, targetListIds: Set<Long>) {
        bookmarkListDao.deleteAllCrossRefsForArticle(articleLink)
        for (listId in targetListIds) {
            bookmarkListDao.insertCrossRef(uk.sume.streamfolio.data.model.ArticleBookmarkListCrossRef(articleLink, listId))
        }
        val isNowBookmarked = targetListIds.isNotEmpty()
        articleDao.updateBookmarkStatus(articleLink, isNowBookmarked)
    }

    suspend fun deleteBookmarkList(listId: Long, moveArticlesToDefault: Boolean = false, targetMoveListId: Long? = null) {
        val defaultList = bookmarkListDao.getDefaultList()
        val defaultListId = defaultList?.id ?: 1L
        val destinationId = targetMoveListId ?: if (moveArticlesToDefault && listId != defaultListId) defaultListId else null

        if (destinationId != null && listId != destinationId) {
            bookmarkListDao.reassignListArticles(listId, destinationId)
        }
        bookmarkListDao.deleteCrossRefsForList(listId)
        bookmarkListDao.deleteList(listId)

        // Ensure articles with 0 remaining list associations get updated isBookmarked = false
        val bookmarkedArticles = articleDao.getBookmarkedAndReadArticlesSync().filter { it.isBookmarked }
        for (article in bookmarkedArticles) {
            val count = bookmarkListDao.getArticleListAssociationCount(article.link)
            if (count == 0) {
                articleDao.updateBookmarkStatus(article.link, false)
            }
        }
    }

    // Custom Feed actions
    fun getCustomFeeds(): Flow<List<CustomFeed>> = customFeedDao.getAllFeeds()
    suspend fun getAllCustomFeedsSync(): List<CustomFeed> = customFeedDao.getAllFeedsSync()
    suspend fun addCustomFeed(feed: CustomFeed) = customFeedDao.insertFeed(feed)
    suspend fun addCustomFeeds(feeds: List<CustomFeed>) = customFeedDao.insertFeeds(feeds)
    suspend fun deleteCustomFeed(feed: CustomFeed) = customFeedDao.deleteFeed(feed)
    suspend fun deleteAllCustomFeeds() = customFeedDao.deleteAllFeeds()

    suspend fun getBookmarkedAndReadArticles(): List<Article> = withContext(Dispatchers.IO) {
        articleDao.getBookmarkedAndReadArticlesSync()
    }

    suspend fun restoreArticles(articles: List<Article>) = withContext(Dispatchers.IO) {
        articleDao.insertArticles(articles)
    }

    suspend fun getAllBookmarkListsSync(): List<BookmarkList> = withContext(Dispatchers.IO) {
        bookmarkListDao.getAllListsSync()
    }

    suspend fun getAllBookmarkCrossRefsSync(): List<ArticleBookmarkListCrossRef> = withContext(Dispatchers.IO) {
        bookmarkListDao.getAllCrossRefsSync()
    }

    suspend fun restoreBookmarkLists(lists: List<BookmarkList>) = withContext(Dispatchers.IO) {
        bookmarkListDao.deleteAllCustomLists()
        bookmarkListDao.insertLists(lists)
    }

    suspend fun restoreBookmarkCrossRefs(crossRefs: List<ArticleBookmarkListCrossRef>) = withContext(Dispatchers.IO) {
        bookmarkListDao.deleteAllCrossRefs()
        bookmarkListDao.insertCrossRefs(crossRefs)
    }

    suspend fun getAllArticlesUnlimitedSync(): List<Article> = withContext(Dispatchers.IO) {
        articleDao.getAllArticlesUnlimitedSync()
    }

    suspend fun deleteArticlesForFeed(sourceUrl: String) = withContext(Dispatchers.IO) {
        articleDao.deleteArticlesBySourceUrl(sourceUrl)
    }

    suspend fun fetchSingleFeed(url: String, category: String) = withContext(Dispatchers.IO) {
        refreshSourceConfigIfDue()
        val allArticles = mutableListOf<Article>()
        try {
            val safeUrl = UrlSecurityValidator.sanitizeUrl(url, requireHttps = true)
            if (safeUrl == null) {
                Log.w("NewsRepository", "Rejected unsafe single feed URL: ${safeHost(url)}")
                return@withContext
            }
            fetchFeedXml(safeUrl)?.let { xml ->
                val parsed = parser.parse(xml, category, feedUrl = safeUrl)
                allArticles.addAll(parsed)
            }
        } catch (e: Exception) {
            Log.e("NewsRepository", "Error fetching single feed: ${safeHost(url)}", e)
        }
        if (allArticles.isNotEmpty()) {
            insertAndPruneArticles(allArticles, category)
        }
    }

    suspend fun clearAllTags() = withContext(Dispatchers.IO) {
        articleDao.clearAllTags()
    }

    suspend fun updateAiSummary(link: String, aiSummary: String?) = withContext(Dispatchers.IO) {
        articleDao.updateAiSummary(link, aiSummary)
    }

    suspend fun updateTranslation(
        link: String,
        translatedTitle: String?,
        translatedBody: String?,
        translatedLanguage: String?,
        detectedLanguage: String?
    ) = withContext(Dispatchers.IO) {
        articleDao.updateTranslation(link, translatedTitle, translatedBody, translatedLanguage, detectedLanguage)
    }

    suspend fun updateDetectedLanguage(link: String, detectedLanguage: String?) = withContext(Dispatchers.IO) {
        articleDao.updateDetectedLanguage(link, detectedLanguage)
    }

    suspend fun updateReadStatus(link: String, isRead: Boolean) = withContext(Dispatchers.IO) {
        articleDao.updateReadStatus(link, isRead)
    }

    private val punctuationRegex = Regex("[^\\p{L}\\p{N}\\s]")
    private val whitespaceRegex = Regex("\\s+")
    private val stopwordsSet = setOf(
        "a", "an", "the", "in", "on", "at", "by", "of", "to", "for", "with", 
        "and", "but", "or", "is", "are", "was", "were", "has", "have", "had", 
        "that", "this", "these", "those", "will", "would", "could", "should",
        "after", "before", "about", "from", "into", "over", "under", "been",
        "says", "said", "reporting", "reports", "latest", "update", "live", "news"
    )
    private val sourceSuffixesList = listOf(
        "bbc news", "bbc", "reuters", "cnn", "ap", "ap news", "the guardian", 
        "new york times", "nytimes", "washington post", "wapo", "fox news",
        "cna", "the straits times", "straits times", "bloomberg"
    )

    private fun cleanTitle(title: String): String {
        var cleaned = title.lowercase().trim()
        cleaned = punctuationRegex.replace(cleaned, " ")
        for (suffix in sourceSuffixesList) {
            if (cleaned.endsWith(suffix)) cleaned = cleaned.removeSuffix(suffix).trim()
            if (cleaned.startsWith(suffix)) cleaned = cleaned.removePrefix(suffix).trim()
        }
        val words = whitespaceRegex.split(cleaned)
            .map { it.trim() }
            .filter { it.length > 2 && !stopwordsSet.contains(it) }
        return words.joinToString(" ")
    }

    private fun calculateJaccardSimilarityFromSets(words1: Set<String>, words2: Set<String>): Float {
        if (words1.isEmpty() && words2.isEmpty()) return 1.0f
        if (words1.isEmpty() || words2.isEmpty()) return 0.0f
        val intersectionSize = words1.intersect(words2).size
        val unionSize = words1.union(words2).size
        return intersectionSize.toFloat() / unionSize.toFloat()
    }

    private suspend fun assignGroupIds(articles: List<Article>, category: String): List<Article> {
        if (articles.isEmpty()) return articles
        val existingArticles = try {
            articleDao.getArticlesByCategorySync(category)
        } catch (e: Exception) {
            emptyList()
        }

        val existingGroups = mutableListOf<MutableList<Article>>()
        val existingWordSets = mutableListOf<Set<String>>()

        for (existing in existingArticles) {
            val wordSet = cleanTitle(existing.title).split(" ").filter { it.isNotBlank() }.toSet()
            var placed = false
            for (i in existingGroups.indices) {
                if (calculateJaccardSimilarityFromSets(existingWordSets[i], wordSet) >= 0.35f) {
                    existingGroups[i].add(existing)
                    placed = true
                    break
                }
            }
            if (!placed) {
                existingGroups.add(mutableListOf(existing))
                existingWordSets.add(wordSet)
            }
        }

        return articles.map { article ->
            val wordSet = cleanTitle(article.title).split(" ").filter { it.isNotBlank() }.toSet()
            var matchedGroupId: String? = article.groupId

            if (matchedGroupId == null) {
                for (i in existingGroups.indices) {
                    if (calculateJaccardSimilarityFromSets(existingWordSets[i], wordSet) >= 0.35f) {
                        val groupLeader = existingGroups[i][0]
                        matchedGroupId = groupLeader.groupId ?: groupLeader.link
                        existingGroups[i].add(article)
                        break
                    }
                }
            }

            if (matchedGroupId == null) {
                matchedGroupId = article.link
                existingGroups.add(mutableListOf(article))
                existingWordSets.add(wordSet)
            }

            article.copy(groupId = matchedGroupId)
        }
    }
}
