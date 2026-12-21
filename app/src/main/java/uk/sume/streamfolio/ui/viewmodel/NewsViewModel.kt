package uk.sume.streamfolio.ui.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import uk.sume.streamfolio.data.local.PreferencesHelper
import uk.sume.streamfolio.data.model.Article
import uk.sume.streamfolio.data.model.CustomFeed
import uk.sume.streamfolio.data.network.NewsRepository
import uk.sume.streamfolio.data.network.DefaultFeedsConfig
import uk.sume.streamfolio.data.network.LinkOnlySources
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URLEncoder
import uk.sume.streamfolio.util.OpmlFeed
import uk.sume.streamfolio.util.UrlSecurityValidator
import uk.sume.streamfolio.playback.TtsPlaybackManager

data class CategoryArticlesState(
    val category: String = "",
    val groups: List<uk.sume.streamfolio.data.model.ArticleGroup> = emptyList()
)

sealed class ToastEvent {
    data class Bookmark(val article: Article, val listName: String) : ToastEvent()
    data class Info(val message: String, val icon: androidx.compose.ui.graphics.vector.ImageVector? = null) : ToastEvent()
}

typealias BookmarkToastEvent = ToastEvent.Bookmark

/** Where the offline translation language pack stands for the current target language. */
sealed class LanguagePackState {
    object Unknown : LanguagePackState()
    data class WaitingForWifi(val lang: String) : LanguagePackState()
    data class Downloading(val lang: String) : LanguagePackState()
    data class Ready(val lang: String) : LanguagePackState()
    data class Failed(val lang: String) : LanguagePackState()
}

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class NewsViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = NewsRepository(application)
    val prefs = PreferencesHelper(application)

    private val _groupSimilarStories = MutableStateFlow(prefs.groupSimilarStories)
    val groupSimilarStories: StateFlow<Boolean> = _groupSimilarStories.asStateFlow()
    private val playbackManager = TtsPlaybackManager.getInstance(application)
    val ttsHelper = playbackManager.ttsHelper
    private val requestedThumbnailRetries = mutableSetOf<String>()

    // AI Translation States & Logic
    private val aiTranslateHelper by lazy { uk.sume.streamfolio.data.network.AiHelperFactory.createTranslateHelper(getApplication()) }

    private val _translatedTitle = MutableStateFlow("")
    val translatedTitle: StateFlow<String> = _translatedTitle.asStateFlow()

    private val _translatedBody = MutableStateFlow("")
    val translatedBody: StateFlow<String> = _translatedBody.asStateFlow()

    private val _isTranslationLoading = MutableStateFlow(false)
    val isTranslationLoading: StateFlow<Boolean> = _isTranslationLoading.asStateFlow()

    private val _translationError = MutableStateFlow<String?>(null)
    val translationError: StateFlow<String?> = _translationError.asStateFlow()

    private val _languagePackState = MutableStateFlow<LanguagePackState>(LanguagePackState.Unknown)
    val languagePackState: StateFlow<LanguagePackState> = _languagePackState.asStateFlow()

    // On-Device AI Summarization
    private val aiSummaryHelper by lazy { uk.sume.streamfolio.data.network.AiHelperFactory.createSummaryHelper(getApplication()) }
    
    private val _isGeminiSupported = MutableStateFlow<Boolean?>(null)
    val isGeminiSupported: StateFlow<Boolean?> = _isGeminiSupported.asStateFlow()

    private val _aiSummaryState = MutableStateFlow<AiSummaryState>(AiSummaryState.Idle)
    val aiSummaryState: StateFlow<AiSummaryState> = _aiSummaryState

    init {
        viewModelScope.launch(Dispatchers.Main) {
            if (!prefs.hasClearedOldTags) {
                repository.clearAllTags()
                prefs.hasClearedOldTags = true
            }
            checkGeminiSupport()
            if (prefs.isAiEnabled) {
                triggerBackgroundAiPreDownload()
            }
            if (prefs.isCompletedOnboarding) {
                refreshCurrentFeed()
                syncAllCategoriesInBackground()
            }
        }
    }

    fun syncAllCategoriesInBackground() {
        viewModelScope.launch(Dispatchers.IO) {
            val categoriesToSync = prefs.selectedCategories.toList()
            val defaultCategories = setOf("Top Stories", "World", "Business", "Technology", "Science", "Sports", "Health", "Entertainment")
            for (cat in categoriesToSync) {
                try {
                    val matchingFeeds = customFeeds.value.filter { it.category == cat }
                    if (matchingFeeds.isNotEmpty()) {
                        repository.fetchCustomFeeds(matchingFeeds, cat)
                    }
                    if (defaultCategories.contains(cat) && prefs.isDefaultFeedsEnabled) {
                        repository.fetchDefaultFeeds(
                            category = cat,
                            language = prefs.language,
                            region = prefs.region,
                            disabledFeedUrls = prefs.disabledFeedUrls,
                            enabledCrossRegionFeeds = prefs.enabledCrossRegionFeeds
                        )
                    }
                    // Debounce to prevent device congestion
                    kotlinx.coroutines.delay(1000)
                } catch (e: Exception) {
                    android.util.Log.e("NewsViewModel", "Background sync failed for category $cat", e)
                }
            }
        }
    }

    // Typography States
    val readerFontFamily = MutableStateFlow(prefs.readerFontFamily)
    val readerFontSize = MutableStateFlow(prefs.readerFontSize)
    val readerLineSpacing = MutableStateFlow(prefs.readerLineSpacing)

    // TTS Word Range & Seek
    val currentWordRange: StateFlow<Pair<Int, Int>?> = ttsHelper.currentWordRange

    private val _showLyricsVisualizer = MutableStateFlow(false)
    val showLyricsVisualizer: StateFlow<Boolean> = _showLyricsVisualizer

    private val _currentArticleDetail = MutableStateFlow<Article?>(null)
    val currentArticleDetail: StateFlow<Article?> = _currentArticleDetail.asStateFlow()

    private val _similarArticlesForDetail = MutableStateFlow<List<Article>>(emptyList())
    val similarArticlesForDetail: StateFlow<List<Article>> = _similarArticlesForDetail.asStateFlow()

    val scrollStates = mutableMapOf<String, androidx.compose.foundation.lazy.LazyListState>()
    val visibleListCounts = mutableMapOf<String, Int>()

    private val _articleLanguage = MutableStateFlow<String?>(null)
    val articleLanguage: StateFlow<String?> = _articleLanguage.asStateFlow()

    fun setShowLyricsVisualizer(show: Boolean) {
        _showLyricsVisualizer.value = show
    }

    fun seekTtsToParagraph(index: Int) {
        playbackManager.seekToParagraph(index)
    }

    fun updateReaderFontFamily(font: String) {
        prefs.readerFontFamily = font
        readerFontFamily.value = font
    }

    fun updateReaderFontSize(size: Float) {
        prefs.readerFontSize = size
        readerFontSize.value = size
    }

    fun updateReaderLineSpacing(spacing: Float) {
        prefs.readerLineSpacing = spacing
        readerLineSpacing.value = spacing
    }

    // TTS playback state shared with the foreground playback service
    val ttsPlaylist: StateFlow<List<Article>> = playbackManager.ttsPlaylist
    val currentTtsArticleIndex: StateFlow<Int> = playbackManager.currentTtsArticleIndex
    val ttsSpeechRate: StateFlow<Float> = playbackManager.ttsSpeechRate
    val sleepTimerRemainingMillis: StateFlow<Long?> = playbackManager.sleepTimerRemainingMillis
    val ttsArticleBody: StateFlow<String> = playbackManager.articleBody
    val isTtsLoadingBody: StateFlow<Boolean> = playbackManager.isLoadingBody

    /** Headline-and-link sources: no audio, summaries or translation. Returns true if [article] is one (and tells the user). */
    private fun rejectLinkOnlyFeature(article: Article?): Boolean {
        if (article == null || !LinkOnlySources.isLinkOnlyArticle(article)) return false
        showInfoToast("Not available for ${article.sourceName}. Open the original article to read it.")
        return true
    }

    fun addToTtsPlaylist(article: Article) {
        if (rejectLinkOnlyFeature(article)) return
        playbackManager.addToTtsPlaylist(article)
    }

    fun playNextInTtsPlaylist(article: Article) {
        if (rejectLinkOnlyFeature(article)) return
        playbackManager.playNextInTtsPlaylist(article)
    }

    fun removeFromTtsPlaylist(article: Article) = playbackManager.removeFromTtsPlaylist(article)

    fun clearTtsPlaylist() = playbackManager.clearTtsPlaylist()

    fun moveTtsPlaylistItem(fromIndex: Int, toIndex: Int) =
        playbackManager.moveTtsPlaylistItem(fromIndex, toIndex)

    fun playTtsPlaylist(startIndex: Int) = playbackManager.playTtsPlaylist(startIndex)

    fun stopSpeakingPlaylist() = playbackManager.stopSpeakingPlaylist()

    fun playOrPausePlaylist() = playbackManager.togglePlayback()

    fun advanceTtsPlaylist() = playbackManager.advanceTtsPlaylist()

    fun playPreviousTtsArticle() = playbackManager.playPreviousArticle()

    fun setSleepTimer(durationMinutes: Int?) = playbackManager.setSleepTimer(durationMinutes)

    fun cancelSleepTimer() = playbackManager.cancelSleepTimer()

    // Current category selector
    private val _selectedCategory = MutableStateFlow("Top Stories")
    val selectedCategory: StateFlow<String> = _selectedCategory

    // Current publisher filter
    private val _selectedPublisher = MutableStateFlow<String?>(null)
    val selectedPublisher: StateFlow<String?> = _selectedPublisher

    private val _prefsChangedSignal = MutableStateFlow(0)
    private val categoryLastRefreshedMap = java.util.concurrent.ConcurrentHashMap<String, Long>()

    // Category articles state holder to prevent cross-category state leaks
    val categoryArticlesState: StateFlow<CategoryArticlesState> = combine(_selectedCategory, _prefsChangedSignal) { category, _ ->
        category
    }
        .flatMapLatest { category ->
            val rawFlow = if (category.startsWith("#")) {
                repository.getAllArticlesUnlimited().map { list ->
                    list.filter { article ->
                        article.tags?.lowercase()?.contains(category.lowercase()) == true
                    }
                }
            } else {
                repository.getArticlesByCategory(category).map { list ->
                    val enabledUrls = DefaultFeedsConfig.getFeedsFor(
                        region = prefs.region,
                        category = category,
                        disabledFeedUrls = prefs.disabledFeedUrls,
                        enabledCrossRegionFeeds = prefs.enabledCrossRegionFeeds
                    ).toSet()

                    list.filter { article ->
                        article.customFeedId != null || enabledUrls.contains(article.sourceUrl)
                    }
                }
            }
            // After a refresh, thumbnail/tag/body enrichment (NewsRepository.fetchDefaultFeeds)
            // writes each article's row individually as its own network fetch completes — up to
            // ~100 separate DB writes trickling in over several seconds. Room re-queries this
            // Flow on every single one, and each re-query re-runs groupSimilarArticles and rebuilds
            // the whole list, which is what was showing up as scroll stutter "as new items load".
            // Debouncing collapses a burst of near-simultaneous writes into one recomposition.
            val flow = rawFlow.debounce(300)
            combine(flow, groupSimilarStories) { list, groupEnabled ->
                val groups = if (groupEnabled) {
                    groupSimilarArticles(list)
                } else {
                    list.map { uk.sume.streamfolio.data.model.ArticleGroup(primary = it, secondary = emptyList()) }
                }
                CategoryArticlesState(category = category, groups = groups)
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Lazily, CategoryArticlesState())

    val articles: StateFlow<List<Article>> = categoryArticlesState
        .map { state -> state.groups.map { it.primary } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val groupedArticles: StateFlow<List<uk.sume.streamfolio.data.model.ArticleGroup>> = categoryArticlesState
        .map { state -> state.groups }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    // Bookmarked articles flow
    val bookmarkedArticles: StateFlow<List<Article>> = repository.getBookmarkedArticles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Custom Feeds flow
    val customFeeds: StateFlow<List<CustomFeed>> = repository.getCustomFeeds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Bookmark Lists flow
    val allBookmarkLists: StateFlow<List<uk.sume.streamfolio.data.model.BookmarkList>> = repository.getAllBookmarkLists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedBookmarkListId = MutableStateFlow<Long?>(null)
    val selectedBookmarkListId: StateFlow<Long?> = _selectedBookmarkListId

    private val _articleForSaveToListSheet = MutableStateFlow<Article?>(null)
    val articleForSaveToListSheet: StateFlow<Article?> = _articleForSaveToListSheet

    private val _toastEvent = MutableStateFlow<ToastEvent?>(null)
    val toastEvent: StateFlow<ToastEvent?> = _toastEvent

    val bookmarkToastEvent: StateFlow<BookmarkToastEvent?> = _toastEvent
        .map { it as? BookmarkToastEvent }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun showInfoToast(message: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null) {
        _toastEvent.value = ToastEvent.Info(message, icon)
    }

    fun clearToastEvent() {
        _toastEvent.value = null
    }

    fun clearBookmarkToastEvent() {
        clearToastEvent()
    }

    // Local & Remote search flows
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    private val _isLoadingSearch = MutableStateFlow(false)
    val isLoadingSearch: StateFlow<Boolean> = _isLoadingSearch

    val searchResults: StateFlow<List<Article>> = _searchQuery
        .debounce(500)
        .flatMapLatest { query ->
            if (query.isBlank()) {
                flowOf(emptyList())
            } else {
                repository.searchArticlesLocal(query).map { list ->
                    val clean = query.trim()
                    if (clean.length <= 3) {
                        val pattern = Regex("\\b" + Regex.escape(clean) + "\\b", RegexOption.IGNORE_CASE)
                        list.filter { article ->
                            pattern.containsMatchIn(article.title) || 
                            pattern.containsMatchIn(article.description)
                        }
                    } else {
                        list
                    }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trendingTopics: StateFlow<List<String>> = combine(
        repository.getAllArticles(),
        customFeeds,
        _prefsChangedSignal
    ) { allArticles, feeds, _ ->
        val activeCategories = if (prefs.isDefaultFeedsEnabled) prefs.selectedCategories else emptySet()
        val activeUrls = mutableSetOf<String>()
        
        for (cat in activeCategories) {
            val defaultFeeds = DefaultFeedsConfig.getFeedsFor(
                region = prefs.region,
                category = cat,
                disabledFeedUrls = prefs.disabledFeedUrls,
                enabledCrossRegionFeeds = prefs.enabledCrossRegionFeeds
            )
            activeUrls.addAll(defaultFeeds)
        }
        
        val enabledCustomFeeds = feeds.filter { 
            !prefs.disabledFeedUrls.contains(it.url) 
        }.map { it.url }
        activeUrls.addAll(enabledCustomFeeds)

        val filteredArticles = allArticles.filter { activeUrls.contains(it.sourceUrl) }

        if (filteredArticles.isEmpty()) {
            listOf("AI", "Climate", "Markets", "Tech", "Science", "Sports", "Health", "Space")
        } else {
            val stopwords = setOf(
                "the", "and", "for", "with", "this", "that", "from", "your", "about", "would", 
                "their", "will", "more", "news", "says", "said", "after", "over", "first", "years", 
                "year", "could", "three", "were", "what", "when", "who", "which", "have", "been", 
                "also", "into", "some", "other", "them", "then", "their", "they", "than", "then",
                "should", "these", "those", "about", "against", "after", "before", "between",
                "under", "through", "during", "without", "around", "about", "against", "among"
            )
            
            val counts = mutableMapOf<String, Int>()
            
            for (article in filteredArticles) {
                if (article.category.isNotBlank() && article.category != "SEARCH" && article.category != "All") {
                    val cat = article.category.trim()
                    counts[cat] = (counts[cat] ?: 0) + 5
                }
                
                if (!article.tags.isNullOrBlank()) {
                    article.tags.split(",").forEach { tag ->
                        val cleanTag = tag.trim()
                        if (cleanTag.isNotBlank() && cleanTag.lowercase() != "news") {
                            counts[cleanTag] = (counts[cleanTag] ?: 0) + 10
                        }
                    }
                }
                
                val words = article.title
                    .split(Regex("[^a-zA-Z0-9#]"))
                    .map { it.trim() }
                    .filter { word ->
                        word.length > 2 && 
                        !stopwords.contains(word.lowercase()) &&
                        word.lowercase() != "news" &&
                        word.any { it.isLetter() }
                    }
                for (word in words) {
                    val displayWord = if (word == word.uppercase()) {
                        word
                    } else {
                        word.replaceFirstChar { it.uppercase() }
                    }
                    counts[displayWord] = (counts[displayWord] ?: 0) + 1
                }
            }
            
            counts.entries
                .sortedByDescending { it.value }
                .map { it.key }
                .filter { it.lowercase() != "search" && it.lowercase() != "all" }
                .take(8)
                .ifEmpty {
                    listOf("AI", "Climate", "Markets", "Tech", "Science", "Sports", "Health", "Space")
                }
        }
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), listOf("AI", "Climate", "Markets", "Tech", "Science", "Sports", "Health", "Space"))

    // Reader Mode State
    private val _articleBody = MutableStateFlow("")
    val articleBody: StateFlow<String> = _articleBody.asStateFlow()

    private val _isLoadingBody = MutableStateFlow(false)
    val isLoadingBody: StateFlow<Boolean> = _isLoadingBody.asStateFlow()

    // Page Refresh States
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing

    // Navigation parameter helper for curation filtering
    var filterCategoryOnSettings: String? = null

    val tabResetEvent = MutableSharedFlow<String>(extraBufferCapacity = 1)
    
    fun triggerTabReset(route: String) {
        tabResetEvent.tryEmit(route)
    }

    private val _pendingArticleUrl = MutableStateFlow<String?>(null)
    val pendingArticleUrl: StateFlow<String?> = _pendingArticleUrl.asStateFlow()

    fun setPendingArticleUrl(url: String?) {
        val safeUrl = url?.let { UrlSecurityValidator.normalizeToHttps(it) }
        _pendingArticleUrl.value = safeUrl
    }

    // Two-pane (list + article) layout on wide windows. While [isSplitLayoutActive] is true (set by
    // AppNavigation: window >= 840dp and the current route is Home, Search or Saved), opening an
    // article selects it here and the article pane shows it, instead of pushing the full-screen
    // `detail_screen/<url>` route. Held in the ViewModel so the selection survives rotation and folding.
    private val _splitSelectedUrl = MutableStateFlow<String?>(null)
    val splitSelectedUrl: StateFlow<String?> = _splitSelectedUrl.asStateFlow()

    // Snapshot state (not a plain field) so list cards that read it recompose when it flips, e.g. on the
    // first frames after rotation, before the navigation route has resolved.
    var isSplitLayoutActive: Boolean by androidx.compose.runtime.mutableStateOf(false)

    fun selectSplitArticle(url: String?) {
        _splitSelectedUrl.value = url
    }

    // Two-pane Settings: the list stays on the left and the chosen screen opens on the right. The
    // first screen is preselected so the pane is never empty.
    private val _splitSettingsRoute = MutableStateFlow("settings_preferences")
    val splitSettingsRoute: StateFlow<String> = _splitSettingsRoute.asStateFlow()

    var isSplitSettingsActive: Boolean by androidx.compose.runtime.mutableStateOf(false)

    fun selectSplitSettings(route: String) {
        _splitSettingsRoute.value = route
    }

    fun selectCategory(category: String) {
        _selectedCategory.value = category
        _selectedPublisher.value = null

        val lastRefreshed = categoryLastRefreshedMap[category] ?: 0L
        val now = System.currentTimeMillis()
        val isStale = (now - lastRefreshed) > 15 * 60 * 1000L

        if (isStale) {
            refreshCurrentFeed(silent = true)
        }
    }

    fun selectPublisher(publisher: String?) {
        _selectedPublisher.value = publisher
    }

    fun refreshCurrentFeed(silent: Boolean = false) {
        viewModelScope.launch {
            if (!silent) {
                _isRefreshing.value = true
            }
            val currentCat = _selectedCategory.value
            if (currentCat.startsWith("#")) {
                if (!silent) _isRefreshing.value = false
                return@launch
            }
            
            // Check if it's a custom feed
            val matchingFeeds = customFeeds.value.filter { it.category == currentCat }
            if (matchingFeeds.isNotEmpty()) {
                repository.fetchCustomFeeds(matchingFeeds, currentCat)
            }
            
            val defaultCategories = setOf("Top Stories", "World", "Business", "Technology", "Science", "Sports", "Health", "Entertainment")
            if (defaultCategories.contains(currentCat) && prefs.isDefaultFeedsEnabled) {
                repository.fetchDefaultFeeds(
                    category = currentCat,
                    language = prefs.language,
                    region = prefs.region,
                    disabledFeedUrls = prefs.disabledFeedUrls,
                    enabledCrossRegionFeeds = prefs.enabledCrossRegionFeeds
                )
            }
            categoryLastRefreshedMap[currentCat] = System.currentTimeMillis()
            if (!silent) {
                _isRefreshing.value = false
            }
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
        if (query.isNotBlank()) {
            viewModelScope.launch {
                _isLoadingSearch.value = true
                val enabledCats = if (prefs.isDefaultFeedsEnabled) prefs.selectedCategories else emptySet()
                repository.searchNewsOnline(
                    query = query,
                    language = prefs.language,
                    region = prefs.region,
                    activeCategories = enabledCats,
                    customFeeds = customFeeds.value,
                    disabledFeedUrls = prefs.disabledFeedUrls,
                    enabledCrossRegionFeeds = prefs.enabledCrossRegionFeeds
                )
                _isLoadingSearch.value = false
            }
        } else {
            _isLoadingSearch.value = false
        }
    }

    private val _recentSearches = MutableStateFlow(prefs.recentSearches)
    val recentSearches: StateFlow<List<String>> = _recentSearches

    fun addRecentSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        val currentList = prefs.recentSearches.toMutableList()
        currentList.remove(trimmed)
        currentList.add(0, trimmed)
        val updatedList = currentList.take(8) // Keep top 8 recent searches
        prefs.recentSearches = updatedList
        _recentSearches.value = updatedList
    }

    fun clearRecentSearches() {
        prefs.recentSearches = emptyList()
        _recentSearches.value = emptyList()
    }

    fun removeRecentSearch(query: String) {
        val currentList = prefs.recentSearches.toMutableList()
        currentList.remove(query)
        prefs.recentSearches = currentList
        _recentSearches.value = currentList
    }


    fun openSaveToListSheet(article: Article) {
        _articleForSaveToListSheet.value = article
    }

    fun closeSaveToListSheet() {
        _articleForSaveToListSheet.value = null
    }

    fun toggleBookmark(article: Article, currentListId: Long? = null) {
        openSaveToListSheet(article)
    }

    fun saveArticleToLists(article: Article, targetListIds: Set<Long>) {
        viewModelScope.launch {
            if (targetListIds.isNotEmpty()) {
                val targetId = targetListIds.last()
                prefs.lastSelectedBookmarkListId = targetId
                val allLists = repository.getAllBookmarkLists().firstOrNull() ?: emptyList()
                val listName = allLists.firstOrNull { it.id == targetId }?.name ?: "Saved"
                _toastEvent.value = ToastEvent.Bookmark(article, listName)
            }
            // An article opened from a shared link is not cached until the reader saves it.
            if (targetListIds.isNotEmpty() && !LinkOnlySources.isLinkOnlyArticle(article) &&
                repository.getArticleByLink(article.link) == null
            ) {
                repository.insertArticle(article)
            }
            repository.saveArticleToLists(article.link, targetListIds)
            val isBookmarkedNow = targetListIds.isNotEmpty()
            if (_currentArticleDetail.value?.link == article.link) {
                _currentArticleDetail.value = _currentArticleDetail.value?.copy(isBookmarked = isBookmarkedNow)
            }
            closeSaveToListSheet()
        }
    }

    fun createBookmarkList(name: String, onCreated: (Long) -> Unit = {}) {
        viewModelScope.launch {
            val newId = repository.createBookmarkList(name)
            if (newId != -1L) {
                onCreated(newId)
            }
        }
    }

    fun deleteBookmarkList(listId: Long, moveArticlesToDefault: Boolean = false, targetMoveListId: Long? = null) {
        viewModelScope.launch {
            repository.deleteBookmarkList(listId, moveArticlesToDefault, targetMoveListId)
            if (_selectedBookmarkListId.value == listId) {
                _selectedBookmarkListId.value = null
            }
        }
    }

    fun selectBookmarkList(listId: Long?) {
        _selectedBookmarkListId.value = listId
    }

    fun getArticlesForBookmarkList(listId: Long): Flow<List<Article>> {
        return repository.getArticlesForBookmarkList(listId)
    }

    fun getListIdsForArticle(articleLink: String): Flow<List<Long>> {
        return repository.getListIdsForArticle(articleLink)
    }

    fun getArticleCountForList(listId: Long): Flow<Int> = repository.getArticleCountForList(listId)

    fun getPreviewThumbnailForList(listId: Long): Flow<String?> = repository.getPreviewThumbnailForList(listId)

    fun deleteBookmark(article: Article) {
        viewModelScope.launch {
            repository.toggleBookmark(article.link, false)
            if (_currentArticleDetail.value?.link == article.link) {
                _currentArticleDetail.value = _currentArticleDetail.value?.copy(isBookmarked = false)
            }
        }
    }

    fun selectArticleForDetail(article: Article) {
        _currentArticleDetail.value = article
        _articleBody.value = article.fullText ?: ""
        _isLoadingBody.value = article.fullText == null
        _similarArticlesForDetail.value = emptyList()
        resetAiSummary()
        clearTranslation()
        if (article.aiSummary != null) {
            if (article.aiSummary == "blocked_by_safety_policy") {
                _aiSummaryState.value = AiSummaryState.Error("This article touches upon sensitive topics that trigger Gemini Nano's built-in local safety policies.")
            } else {
                _aiSummaryState.value = AiSummaryState.Success(article.aiSummary)
            }
        }
    }

    fun loadArticleBody(url: String) {
        if (_currentArticleDetail.value?.link != url) {
            _currentArticleDetail.value = null
            _articleBody.value = ""
            _isLoadingBody.value = true
            _similarArticlesForDetail.value = emptyList()
            resetAiSummary()
            clearTranslation()
        }
        viewModelScope.launch(Dispatchers.IO) {
            var art = _currentArticleDetail.value
            if (art == null || art.link != url) {
                art = repository.getArticleByLink(url)
                _currentArticleDetail.value = art
            }

            // Check if this article is already active in the reader/speech playlist.
            // If yes, do not clear the body or stop the playback.
            val list = ttsPlaylist.value
            val activeIdx = currentTtsArticleIndex.value
            if (activeIdx != -1 && activeIdx < list.size && list[activeIdx].link == url) {
                _articleBody.value = ttsArticleBody.value
                _isLoadingBody.value = isTtsLoadingBody.value
                return@launch
            }

            _isLoadingBody.value = true
            _articleBody.value = ""
            _articleLanguage.value = null
            withContext(Dispatchers.Main) {
                resetAiSummary()
            }
            if (art?.aiSummary != null) {
                if (art.aiSummary == "blocked_by_safety_policy") {
                    _aiSummaryState.value = AiSummaryState.Error("This article touches upon sensitive topics that trigger Gemini Nano's built-in local safety policies.")
                } else {
                    _aiSummaryState.value = AiSummaryState.Success(art.aiSummary)
                }
            }
            withContext(Dispatchers.Main) {
                ttsHelper.stop() // Stop playing previous article
            }
            
            var cachedArticle = art
            if (cachedArticle != null) {
                repository.updateReadStatus(url, true)
                _currentArticleDetail.value = cachedArticle.copy(isRead = true)
            }

            // Link-only sources: never fetch, scrape, store or process the article. The detail
            // screen shows the original page in its Web View instead.
            LinkOnlySources.forUrl(url)?.let { source ->
                if (cachedArticle == null) {
                    _currentArticleDetail.value = Article(
                        link = url,
                        title = source.displayName,
                        description = "",
                        pubDate = "",
                        sourceName = source.displayName,
                        sourceUrl = url,
                        category = "NEWS"
                    )
                }
                _articleBody.value = ""
                _isLoadingBody.value = false
                return@launch
            }

            if (cachedArticle != null && cachedArticle.fullText != null) {
                _articleBody.value = cachedArticle.fullText
                _isLoadingBody.value = false
            } else if (cachedArticle != null) {
                val body = repository.fetchArticleBody(url)
                _articleBody.value = body
                _isLoadingBody.value = false
                if (body.isNotBlank() && !body.startsWith("Failed to load") && !body.startsWith("Unable to parse")) {
                    repository.updateFullText(url, body)
                }
            } else {
                // Scrape page metadata dynamically to build transient article
                try {
                    val transientArticle = repository.scrapeTransientArticle(url)
                    _currentArticleDetail.value = transientArticle

                    val body = repository.fetchArticleBody(url)
                    _articleBody.value = body
                    _isLoadingBody.value = false
                    // Kept in memory only: a link from outside the app must not add stories to the
                    // feeds. It is stored if the reader saves it (saveArticleToLists).
                    if (transientArticle != null && body.isNotBlank() && !body.startsWith("Failed to load") && !body.startsWith("Unable to parse")) {
                        _currentArticleDetail.value = transientArticle.copy(fullText = body)
                    }
                } catch (e: Exception) {
                    val fallbackArt = Article(
                        link = url,
                        title = "Shared Article",
                        description = "Shared Web Article",
                        pubDate = java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", java.util.Locale.US).format(java.util.Date()),
                        sourceName = url.toHttpUrlOrNull()?.host?.removePrefix("www.") ?: "Web",
                        sourceUrl = url,
                        category = NewsRepository.SHARED_CATEGORY,
                        thumbnailUrl = null
                    )
                    _currentArticleDetail.value = fallbackArt
                    _articleBody.value = "Unable to load article content automatically. Please switch to Web View to read this story."
                    _isLoadingBody.value = false
                }
            }
            val currentBody = _articleBody.value
            val currentTitle = _currentArticleDetail.value?.title ?: ""
            if (currentBody.isNotBlank() && 
                !currentBody.startsWith("Failed to load") && !currentBody.startsWith("Unable to parse") && !currentBody.startsWith("Unable to load")) {
                val cachedArt = repository.getArticleByLink(url)
                val lang = cachedArt?.detectedLanguage ?: run {
                    val helper = aiTranslateHelper
                    val detected = if (helper != null) {
                        helper.identifyLanguage(currentTitle + " " + currentBody.take(100))
                    } else {
                        "en"
                    }
                    if (cachedArt != null) {
                        repository.updateDetectedLanguage(url, detected)
                    }
                    detected
                }
                _articleLanguage.value = lang
                val target = _translationTargetLanguage.value
                if (prefs.isAiEnabled && prefs.isTranslationEnabled && lang != target) {
                    if (cachedArt?.translatedLanguage == target && cachedArt.translatedTitle != null && cachedArt.translatedBody != null) {
                        _translatedTitle.value = cachedArt.translatedTitle
                        _translatedBody.value = cachedArt.translatedBody
                    } else {
                        translateArticleText(currentTitle, currentBody)
                    }
                }
            }
        }
    }

    // A plain suspend function (not a viewModelScope.launch) so it runs as part of the caller's
    // own coroutine. DetailScreen calls this from a LaunchedEffect(url) gated on
    // animatedVisibilityScope.transition.isRunning, so this both (a) never competes with the
    // open-article animation, since it only starts once that finishes, and (b) is genuinely
    // cancelled — not just superseded — if the user navigates away before it completes, since
    // cancelling the LaunchedEffect cancels this suspend call with it. That fixes a real race
    // where a stale scan for a previous article could otherwise overwrite the results for
    // whichever one is showing now.
    suspend fun loadSimilarArticles(url: String) {
        try {
            val art = _currentArticleDetail.value?.takeIf { it.link == url }
                ?: repository.getArticleByLink(url)
            if (art == null) return

            // NewsRepository.assignGroupIds() persists groupId on every refresh, so this is
            // normally a cheap indexed lookup. The live Jaccard scan is only a fallback for
            // articles that predate that feature and were never assigned a groupId at all — a
            // genuinely unique article still gets its own non-null groupId (see assignGroupIds'
            // "group of one" fallback), so this isn't hit for ordinary unique stories, only for
            // stale pre-migration rows.
            val similar = if (!art.groupId.isNullOrBlank()) {
                repository.getArticlesByGroupId(art.groupId, art.link)
            } else {
                val allArticles = repository.getAllArticlesUnlimitedSync()
                allArticles.filter { other ->
                    other.link != art.link && calculateJaccardSimilarity(art.title, other.title) >= 0.35f
                }
            }
            if (_currentArticleDetail.value?.link == url) {
                _similarArticlesForDetail.value = similar
            }
        } catch (e: Exception) {
            android.util.Log.e("NewsViewModel", "Error loading similar articles: ${e.message}")
        }
    }

    fun speakArticle(article: Article) {
        if (rejectLinkOnlyFeature(article)) return
        playbackManager.speakArticle(article)
    }

    fun stopSpeaking() {
        playbackManager.stopSpeakingPlaylist()
    }

    // Custom Feed actions
    fun addCustomRssFeed(title: String, url: String, category: String) {
        viewModelScope.launch {
            val safeUrl = UrlSecurityValidator.sanitizeUrl(url, requireHttps = true)
            if (safeUrl == null) {
                android.util.Log.w("NewsViewModel", "Rejected unsafe custom feed URL")
                return@launch
            }
            val feed = CustomFeed(title = title, url = safeUrl, category = category)
            repository.addCustomFeed(feed)
            refreshCurrentFeed()
        }
    }

    fun updateCustomRssFeed(feed: CustomFeed) {
        viewModelScope.launch {
            val safeUrl = UrlSecurityValidator.sanitizeUrl(feed.url, requireHttps = true)
            if (safeUrl == null) {
                android.util.Log.w("NewsViewModel", "Rejected unsafe custom feed URL")
                return@launch
            }
            repository.addCustomFeed(feed.copy(url = safeUrl))
            refreshCurrentFeed()
        }
    }

    fun importCustomRssFeeds(feeds: List<OpmlFeed>, categoryMapping: Map<String, String>, selectedCategories: Set<String>) {
        viewModelScope.launch {
            val existingFeeds = repository.getAllCustomFeedsSync()
            val existingUrls = existingFeeds.map { it.url.trim().lowercase() }.toSet()

            for (opmlFeed in feeds) {
                if (selectedCategories.contains(opmlFeed.category)) {
                    val mappedCategory = categoryMapping[opmlFeed.category] ?: opmlFeed.category
                    val safeUrl = UrlSecurityValidator.sanitizeUrl(opmlFeed.xmlUrl, requireHttps = true)
                    if (safeUrl == null) {
                        android.util.Log.w("NewsViewModel", "Rejected unsafe OPML feed URL: ${UrlSecurityValidator.normalizeUrl(opmlFeed.xmlUrl)?.toHttpUrlOrNull()?.host ?: "[invalid]"}")
                        continue
                    }
                    if (existingUrls.contains(safeUrl.lowercase())) {
                        continue
                    }
                    val feed = CustomFeed(
                        title = opmlFeed.title.trim(),
                        url = safeUrl,
                        category = mappedCategory.trim()
                    )
                    repository.addCustomFeed(feed)
                }
            }
            refreshCurrentFeed()
        }
    }

    private fun reloadPreferencesToStateFlows() {
        readerFontFamily.value = prefs.readerFontFamily
        readerFontSize.value = prefs.readerFontSize
        readerLineSpacing.value = prefs.readerLineSpacing
        _isAiEnabled.value = prefs.isAiEnabled
        _isTranslationEnabled.value = prefs.isTranslationEnabled
        _isSummaryEnabled.value = prefs.isSummaryEnabled
        _isSmartTagsEnabled.value = prefs.isSmartTagsEnabled
        _translationTargetLanguage.value = prefs.translationTargetLanguage
        _hasSeenAiSpotlight.value = prefs.hasSeenAiSpotlight
        _hasSeenSwipeHint.value = prefs.hasSeenSwipeHint
        _swipeLeftAction.value = prefs.swipeLeftAction
        _swipeRightAction.value = prefs.swipeRightAction
        playbackManager.setTtsSpeechRate(prefs.ttsSpeechRate)
    }

    suspend fun generateBackupJson(): String {
        val feeds = repository.getAllCustomFeedsSync()
        val articles = repository.getBookmarkedAndReadArticles()
        val lists = repository.getAllBookmarkListsSync()
        val crossRefs = repository.getAllBookmarkCrossRefsSync()
        return uk.sume.streamfolio.util.BackupHelper.generateBackupJson(
            getApplication(),
            feeds,
            articles,
            lists,
            crossRefs
        )
    }

    fun restoreSettingsBackup(backupJson: String, onSuccess: () -> Unit, onError: (Exception) -> Unit) {
        viewModelScope.launch {
            try {
                repository.deleteAllCustomFeeds()
                val parsed = uk.sume.streamfolio.util.BackupHelper.parseBackupJson(backupJson)
                repository.addCustomFeeds(parsed.customFeeds)
                if (parsed.articles.isNotEmpty()) {
                    repository.restoreArticles(parsed.articles)
                }
                if (parsed.bookmarkLists.isNotEmpty()) {
                    repository.restoreBookmarkLists(parsed.bookmarkLists)
                }
                if (parsed.crossRefs.isNotEmpty()) {
                    repository.restoreBookmarkCrossRefs(parsed.crossRefs)
                }
                parsed.applyPreferences(prefs)
                reloadPreferencesToStateFlows()
                refreshCurrentFeed()
                withContext(Dispatchers.Main) {
                    onSuccess()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    onError(e)
                }
            }
        }
    }

    fun removeCustomRssFeed(feed: CustomFeed) {
        viewModelScope.launch {
            repository.deleteCustomFeed(feed)
            if (_selectedCategory.value == feed.category) {
                val hasRemaining = customFeeds.value.any { it.category == feed.category && it.id != feed.id }
                if (!hasRemaining) {
                    _selectedCategory.value = "Top Stories"
                }
            }
        }
    }

    fun updatePreferences(language: String, region: String) {
        val regionChanged = prefs.region != region
        val langChanged = prefs.language != language

        prefs.language = language
        prefs.region = region

        if (regionChanged || langChanged) {
            categoryLastRefreshedMap.clear()
            triggerPrefsChanged()
            refreshCurrentFeed()
            syncAllCategoriesInBackground()
        }
    }

    // AI Toggle States
    private val _isAiEnabled = MutableStateFlow(prefs.isAiEnabled)
    val isAiEnabled: StateFlow<Boolean> = _isAiEnabled.asStateFlow()

    private val _isTranslationEnabled = MutableStateFlow(prefs.isTranslationEnabled)
    val isTranslationEnabled: StateFlow<Boolean> = _isTranslationEnabled.asStateFlow()

    private val _isSummaryEnabled = MutableStateFlow(prefs.isSummaryEnabled)
    val isSummaryEnabled: StateFlow<Boolean> = _isSummaryEnabled.asStateFlow()

    private val _isSmartTagsEnabled = MutableStateFlow(prefs.isSmartTagsEnabled)
    val isSmartTagsEnabled: StateFlow<Boolean> = _isSmartTagsEnabled.asStateFlow()

    private val _translationTargetLanguage = MutableStateFlow(prefs.translationTargetLanguage)
    val translationTargetLanguage: StateFlow<String> = _translationTargetLanguage.asStateFlow()

    private val _hasSeenAiSpotlight = MutableStateFlow(prefs.hasSeenAiSpotlight)
    val hasSeenAiSpotlight: StateFlow<Boolean> = _hasSeenAiSpotlight.asStateFlow()

    private val _hasSeenSwipeHint = MutableStateFlow(prefs.hasSeenSwipeHint)
    val hasSeenSwipeHint: StateFlow<Boolean> = _hasSeenSwipeHint.asStateFlow()

    // Dynamic Tag Filter state
    private val _selectedDynamicTag = MutableStateFlow<String?>(null)
    val selectedDynamicTag: StateFlow<String?> = _selectedDynamicTag.asStateFlow()

    private val _swipeLeftAction = MutableStateFlow(prefs.swipeLeftAction)
    val swipeLeftAction: StateFlow<String> = _swipeLeftAction.asStateFlow()

    private val _swipeRightAction = MutableStateFlow(prefs.swipeRightAction)
    val swipeRightAction: StateFlow<String> = _swipeRightAction.asStateFlow()

    private val _useDynamicColors = MutableStateFlow(prefs.useDynamicColors)
    val useDynamicColors: StateFlow<Boolean> = _useDynamicColors.asStateFlow()


    private val _broadsheetTheme = MutableStateFlow(prefs.broadsheetTheme)
    val broadsheetTheme: StateFlow<Boolean> = _broadsheetTheme.asStateFlow()

    /** Applies one of "default", "dynamic" (Material You) or "broadsheet"; the three are mutually exclusive. */
    fun setAppTheme(theme: String) {
        setUseDynamicColors(theme == "dynamic")
        setBroadsheetTheme(theme == "broadsheet")
    }

    fun setBroadsheetTheme(enabled: Boolean) {
        prefs.broadsheetTheme = enabled
        _broadsheetTheme.value = enabled
    }

    fun setTtsSpeechRate(rate: Float) {
        playbackManager.setTtsSpeechRate(rate)
    }

    fun setUseDynamicColors(enabled: Boolean) {
        prefs.useDynamicColors = enabled
        _useDynamicColors.value = enabled
    }

    fun setGroupSimilarStories(enabled: Boolean) {
        prefs.groupSimilarStories = enabled
        _groupSimilarStories.value = enabled
    }

    fun setSwipeLeftAction(action: String) {
        prefs.swipeLeftAction = action
        _swipeLeftAction.value = action
    }

    fun setSwipeRightAction(action: String) {
        prefs.swipeRightAction = action
        _swipeRightAction.value = action
    }

    fun toggleReadStatus(article: Article) {
        viewModelScope.launch {
            val newStatus = !article.isRead
            repository.updateReadStatus(article.link, newStatus)
            if (_currentArticleDetail.value?.link == article.link) {
                _currentArticleDetail.value = _currentArticleDetail.value?.copy(isRead = newStatus)
            }
        }
    }

    fun markAsRead(article: Article) {
        viewModelScope.launch {
            repository.updateReadStatus(article.link, true)
            if (_currentArticleDetail.value?.link == article.link) {
                _currentArticleDetail.value = _currentArticleDetail.value?.copy(isRead = true)
            }
        }
    }

    fun setDynamicTagFilter(tag: String?) {
        _selectedDynamicTag.value = tag
    }

    fun setAiEnabled(enabled: Boolean) {
        prefs.isAiEnabled = enabled
        _isAiEnabled.value = enabled
        if (enabled) {
            triggerBackgroundAiPreDownload()
        }
    }

    fun setTranslationEnabled(enabled: Boolean) {
        prefs.isTranslationEnabled = enabled
        _isTranslationEnabled.value = enabled
    }

    fun setSummaryEnabled(enabled: Boolean) {
        prefs.isSummaryEnabled = enabled
        _isSummaryEnabled.value = enabled
    }

    fun setSmartTagsEnabled(enabled: Boolean) {
        prefs.isSmartTagsEnabled = enabled
        _isSmartTagsEnabled.value = enabled
    }

    fun setTranslationTargetLanguage(lang: String) {
        prefs.translationTargetLanguage = lang
        _translationTargetLanguage.value = lang
        _languagePackState.value = LanguagePackState.Unknown
    }

    fun setHasSeenAiSpotlight(seen: Boolean) {
        prefs.hasSeenAiSpotlight = seen
        _hasSeenAiSpotlight.value = seen
    }

    fun setHasSeenSwipeHint(seen: Boolean) {
        prefs.hasSeenSwipeHint = seen
        _hasSeenSwipeHint.value = seen
    }

    fun translateArticleText(title: String, body: String) {
        if (rejectLinkOnlyFeature(_currentArticleDetail.value)) return
        _isTranslationLoading.value = true
        _translationError.value = null
        viewModelScope.launch {
            try {
                val helper = aiTranslateHelper
                if (helper == null) {
                    _translationError.value = "Translation service is not supported on this device."
                    return@launch
                }
                val detectedSrc = helper.identifyLanguage(title + " " + body.take(100))
                val target = _translationTargetLanguage.value
                
                if (detectedSrc == target) {
                    return@launch
                }

                val tTitle = helper.translateText(title, detectedSrc, target)
                val tBody = helper.translateText(body, detectedSrc, target)

                _translatedTitle.value = tTitle
                _translatedBody.value = tBody
                
                _currentArticleDetail.value?.link?.let { link ->
                    repository.updateTranslation(link, tTitle, tBody, target, detectedSrc)
                }
            } catch (e: Exception) {
                _translationError.value = e.message ?: "Translation download or inference failed."
            } finally {
                _isTranslationLoading.value = false
            }
        }
    }

    fun clearTranslation() {
        _translatedTitle.value = ""
        _translatedBody.value = ""
        _translationError.value = null
    }

    /**
     * Pre-downloads the offline translation pack for the target language and the Gemini Nano feature.
     * On a metered connection (mobile data, hotspot) nothing is downloaded until the user confirms
     * with [userConfirmed] = true; [languagePackState] then reports WaitingForWifi so the UI can offer "Download now".
     */
    fun triggerBackgroundAiPreDownload(userConfirmed: Boolean = false) {
        viewModelScope.launch {
            val target = _translationTargetLanguage.value
            val translateHelper = aiTranslateHelper
            val metered = uk.sume.streamfolio.util.NetworkMonitor.isMetered(getApplication())

            if (translateHelper != null) {
                try {
                    val alreadyThere = translateHelper.isLanguagePackDownloaded(target)
                    if (alreadyThere) {
                        _languagePackState.value = LanguagePackState.Ready(target)
                    } else if (metered && !userConfirmed) {
                        _languagePackState.value = LanguagePackState.WaitingForWifi(target)
                    } else {
                        _languagePackState.value = LanguagePackState.Downloading(target)
                        translateHelper.translateText("Hello", "en", target)
                        _languagePackState.value = LanguagePackState.Ready(target)
                    }
                } catch (e: Throwable) {
                    _languagePackState.value = LanguagePackState.Failed(target)
                    android.util.Log.d("NewsViewModel", "Background AI translation pre-download failed/skipped: ${e.message}")
                }
            }

            if (metered && !userConfirmed) return@launch
            try {
                val helper = aiSummaryHelper
                if (helper != null) {
                    val status = helper.checkFeatureStatus()
                    if (status == 1) { // DOWNLOADABLE
                        helper.downloadFeature()
                    }
                }
            } catch (e: Throwable) {
                android.util.Log.d("NewsViewModel", "Background AI summary pre-download failed/skipped: ${e.message}")
            }
        }
    }


    fun checkGeminiSupport() {
        viewModelScope.launch {
            try {
                val helper = aiSummaryHelper
                if (helper == null) {
                    _isGeminiSupported.value = false
                } else {
                    val status = helper.checkFeatureStatus()
                    _isGeminiSupported.value = status != 0 // 0 is UNAVAILABLE
                }
            } catch (e: Throwable) {
                _isGeminiSupported.value = false
            }
        }
    }


    fun generateAiSummary(text: String) {
        if (rejectLinkOnlyFeature(_currentArticleDetail.value)) return
        if (text.isBlank()) {
            _aiSummaryState.value = AiSummaryState.Error("Article content is empty or unavailable.")
            return
        }
        _aiSummaryState.value = AiSummaryState.Loading
        
        viewModelScope.launch {
            try {
                val helper = aiSummaryHelper
                if (helper == null) {
                    _aiSummaryState.value = AiSummaryState.Error("Gemini Nano features are not supported on this device.")
                    return@launch
                }
                val status = helper.checkFeatureStatus()
                if (status == 1) { // DOWNLOADABLE
                    _aiSummaryState.value = AiSummaryState.DownloadingModel
                    helper.downloadFeature()
                    val summary = helper.summarizeText(text)
                    _aiSummaryState.value = AiSummaryState.Success(summary)
                    _currentArticleDetail.value?.link?.let { link ->
                        repository.updateAiSummary(link, summary)
                    }
                    return@launch
                } else if (status == 2) { // DOWNLOADING
                    _aiSummaryState.value = AiSummaryState.DownloadingModel
                    return@launch
                } else if (status == 0) { // UNAVAILABLE
                    _aiSummaryState.value = AiSummaryState.Error("This feature requires Gemini Nano (AICore), which is not available on this device.")
                    return@launch
                }
                
                val summary = helper.summarizeText(text)
                _aiSummaryState.value = AiSummaryState.Success(summary)
                _currentArticleDetail.value?.link?.let { link ->
                    repository.updateAiSummary(link, summary)
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                
                val domainError = uk.sume.streamfolio.data.network.AiSummaryException.map(e, text.length)
                
                when (domainError) {
                    is uk.sume.streamfolio.data.network.AiSummaryException.InputTooLongException -> {
                        try {
                            val helper = aiSummaryHelper
                            if (helper != null) {
                                val fallbackText = uk.sume.streamfolio.data.network.TextSummarizerPreprocessor.preprocessArticleText(text, maxChars = 3000)
                                val fallbackSummary = helper.summarizeText(fallbackText)
                                _aiSummaryState.value = AiSummaryState.Success(fallbackSummary)
                                _currentArticleDetail.value?.link?.let { link ->
                                    repository.updateAiSummary(link, fallbackSummary)
                                }
                                return@launch
                            }
                        } catch (_: Throwable) {}
                        
                        _aiSummaryState.value = AiSummaryState.Error("Article length exceeds local AI capacity. Standard preview is shown below.")
                    }
                    is uk.sume.streamfolio.data.network.AiSummaryException.SafetyPolicyViolationException -> {
                        _aiSummaryState.value = AiSummaryState.Error("safety policy check failed")
                        _currentArticleDetail.value?.link?.let { link ->
                            repository.updateAiSummary(link, "blocked_by_safety_policy")
                        }
                    }
                    is uk.sume.streamfolio.data.network.AiSummaryException.ModelNotAvailableException -> {
                        _aiSummaryState.value = AiSummaryState.Error("Gemini Nano (AICore) is not available or needs updating on this device.")
                    }
                    is uk.sume.streamfolio.data.network.AiSummaryException.UnknownAiException -> {
                        _aiSummaryState.value = AiSummaryState.Error("Unable to generate AI key insights at this time. Standard RSS preview is provided below.")
                    }
                }
            }
        }
    }

    fun resetAiSummary() {
        _aiSummaryState.value = AiSummaryState.Idle
    }

    fun deleteArticlesForFeed(sourceUrl: String) {
        viewModelScope.launch {
            repository.deleteArticlesForFeed(sourceUrl)
        }
    }

    fun fetchSingleFeed(url: String, category: String) {
        viewModelScope.launch {
            repository.fetchSingleFeed(url, category)
        }
    }

    fun requestThumbnailOnDemand(article: Article) {
        val link = article.link
        val needsThumbnail = article.thumbnailUrl.isNullOrBlank() || article.thumbnailUrl == "failed"
        if (!needsThumbnail) return
        if (!requestedThumbnailRetries.add(link)) return

        viewModelScope.launch(Dispatchers.IO) {
            try {
                repository.resolveThumbnailIfNeeded(link)
            } catch (e: Exception) {
                android.util.Log.d("NewsViewModel", "On-demand thumbnail retry failed: ${UrlSecurityValidator.normalizeUrl(link)?.toHttpUrlOrNull()?.host ?: "[invalid]"}: ${e.message}")
            }
        }
    }

    fun triggerPrefsChanged() {
        _prefsChangedSignal.value = _prefsChangedSignal.value + 1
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

    fun cleanTitle(title: String): String {
        var cleaned = title.lowercase().trim()
        cleaned = punctuationRegex.replace(cleaned, " ")
        
        for (suffix in sourceSuffixesList) {
            if (cleaned.endsWith(suffix)) {
                cleaned = cleaned.removeSuffix(suffix).trim()
            }
            if (cleaned.startsWith(suffix)) {
                cleaned = cleaned.removePrefix(suffix).trim()
            }
        }
        
        val words = whitespaceRegex.split(cleaned)
            .map { it.trim() }
            .filter { it.length > 2 && !stopwordsSet.contains(it) }
        
        return words.joinToString(" ")
    }

    fun calculateJaccardSimilarityFromSets(words1: Set<String>, words2: Set<String>): Float {
        if (words1.isEmpty() && words2.isEmpty()) return 1.0f
        if (words1.isEmpty() || words2.isEmpty()) return 0.0f
        
        val intersectionSize = words1.intersect(words2).size
        val unionSize = words1.union(words2).size
        return intersectionSize.toFloat() / unionSize.toFloat()
    }

    fun calculateJaccardSimilarity(title1: String, title2: String): Float {
        val words1 = cleanTitle(title1).split(" ").filter { it.isNotBlank() }.toSet()
        val words2 = cleanTitle(title2).split(" ").filter { it.isNotBlank() }.toSet()
        return calculateJaccardSimilarityFromSets(words1, words2)
    }

    fun groupSimilarArticles(articles: List<Article>, threshold: Float = 0.35f): List<uk.sume.streamfolio.data.model.ArticleGroup> {
        if (articles.isEmpty()) return emptyList()

        // Fast path O(N): Check if articles have pre-computed persistent groupId assigned
        val hasGroupIds = articles.any { !it.groupId.isNullOrBlank() }
        if (hasGroupIds) {
            val groupedMap = articles.groupBy { it.groupId ?: it.link }
            return groupedMap.values.map { articleList ->
                val sortedGroup = articleList.sortedWith(
                    compareByDescending<Article> { it.thumbnailUrl != null && it.thumbnailUrl.isNotBlank() && it.thumbnailUrl != "failed" }
                        .thenByDescending { it.description.length }
                        .thenByDescending { it.pubDate }
                )
                uk.sume.streamfolio.data.model.ArticleGroup(
                    primary = sortedGroup[0],
                    secondary = sortedGroup.drop(1)
                )
            }.sortedByDescending { it.primary.pubDate }
        }

        val wordSets = articles.map { article ->
            cleanTitle(article.title).split(" ").filter { it.isNotBlank() }.toSet()
        }

        val groups = mutableListOf<MutableList<Int>>()
        
        for (i in articles.indices) {
            var placed = false
            val wordSet = wordSets[i]
            for (group in groups) {
                val primaryIndex = group[0]
                val similarity = calculateJaccardSimilarityFromSets(wordSets[primaryIndex], wordSet)
                if (similarity >= threshold) {
                    group.add(i)
                    placed = true
                    break
                }
            }
            if (!placed) {
                groups.add(mutableListOf(i))
            }
        }
        
        return groups.map { indexGroup ->
            val articleList = indexGroup.map { articles[it] }
            val sortedGroup = articleList.sortedWith(
                compareByDescending<Article> { it.thumbnailUrl != null && it.thumbnailUrl.isNotBlank() && it.thumbnailUrl != "failed" }
                    .thenByDescending { it.description.length }
                    .thenByDescending { it.pubDate }
            )
            uk.sume.streamfolio.data.model.ArticleGroup(
                primary = sortedGroup[0],
                secondary = sortedGroup.drop(1)
            )
        }.sortedByDescending { it.primary.pubDate }
    }
}

sealed interface AiSummaryState {
    object Idle : AiSummaryState
    object Loading : AiSummaryState
    object DownloadingModel : AiSummaryState
    data class Success(val summary: String) : AiSummaryState
    data class Error(val message: String) : AiSummaryState
}
