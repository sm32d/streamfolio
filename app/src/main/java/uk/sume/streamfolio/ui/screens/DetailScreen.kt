package uk.sume.streamfolio.ui.screens

import uk.sume.streamfolio.ui.theme.BroadsheetLabelFamily
import uk.sume.streamfolio.ui.theme.BroadsheetBodyFamily
import uk.sume.streamfolio.ui.theme.BroadsheetHeadlineFamily
import uk.sume.streamfolio.ui.theme.LocalBroadsheet
import uk.sume.streamfolio.ui.theme.cornerShape

import android.content.Intent
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import kotlinx.coroutines.delay
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Hearing
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import uk.sume.streamfolio.data.network.LinkOnlySources
import uk.sume.streamfolio.util.NetworkMonitor
import uk.sume.streamfolio.util.ShareLinks
import androidx.compose.ui.draw.clipToBounds
import uk.sume.streamfolio.ui.components.PublisherAvatar
import uk.sume.streamfolio.ui.components.SaveToListBottomSheet
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.navigation.NavController
import coil.compose.AsyncImage
import coil.request.ImageRequest
import okhttp3.Headers
import uk.sume.streamfolio.ui.theme.getThemeBackgroundBrush


import uk.sume.streamfolio.ui.components.TextSkeletonLoader
import uk.sume.streamfolio.ui.viewmodel.NewsViewModel
import androidx.compose.foundation.BorderStroke
import uk.sume.streamfolio.ui.viewmodel.AiSummaryState
import uk.sume.streamfolio.util.UrlSecurityValidator

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun DetailScreen(
    navController: NavController,
    viewModel: NewsViewModel,
    url: String,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    // True when shown in the article pane of the two-pane layout: there is no screen to go back
    // to, so the back arrow is hidden and in-article navigation (related stories) swaps the pane.
    embedded: Boolean = false
) {
    val rawArticleState = viewModel.currentArticleDetail.collectAsState()
    val article = remember(rawArticleState.value, url) {
        if (rawArticleState.value?.link == url) rawArticleState.value else null
    }

    val isAiEnabled by viewModel.isAiEnabled.collectAsState()
    val isTranslationEnabled by viewModel.isTranslationEnabled.collectAsState()
    val isSummaryEnabled by viewModel.isSummaryEnabled.collectAsState()
    val isSmartTagsEnabled by viewModel.isSmartTagsEnabled.collectAsState()
    val isGeminiSupported by viewModel.isGeminiSupported.collectAsState()

    val translatedTitle by viewModel.translatedTitle.collectAsState()
    val translatedBody by viewModel.translatedBody.collectAsState()
    val isTranslationLoading by viewModel.isTranslationLoading.collectAsState()
    val translationError by viewModel.translationError.collectAsState()
    val articleLanguage by viewModel.articleLanguage.collectAsState()
    val targetLang by viewModel.translationTargetLanguage.collectAsState()

    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    DisposableEffect(Unit) {
        onDispose {
            viewModel.clearTranslation()
        }
    }

    LaunchedEffect(translationError) {
        translationError?.let { err ->
            Toast.makeText(context, "Translation error: $err", Toast.LENGTH_LONG).show()
        }
    }
    val isDark = isSystemInDarkTheme()
    val bgBrush = getThemeBackgroundBrush()

    // Link-only sources (headline + link): no Reader, audio, summary or translation. The original
    // page is shown in the Web View instead.
    val isLinkOnly = remember(url) { LinkOnlySources.isLinkOnlyUrl(url) }
    var currentTab by remember(url) { mutableStateOf(if (isLinkOnly) "Web" else "Reader") } // "Reader" or "Web"
    


    val rawArticleBody by viewModel.articleBody.collectAsState()
    val articleBody = remember(rawArticleBody, rawArticleState.value, url) {
        if (rawArticleState.value?.link == url) rawArticleBody else ""
    }
    val rawIsLoadingBody by viewModel.isLoadingBody.collectAsState()
    val isLoadingBody = remember(rawIsLoadingBody, rawArticleState.value, url) {
        if (rawArticleState.value?.link == url) rawIsLoadingBody else true
    }
    val isTtsPlaying by viewModel.ttsHelper.isPlaying.collectAsState()
    val ttsParagraphIndex by viewModel.ttsHelper.currentParagraphIndex.collectAsState()

    val fontFamily by viewModel.readerFontFamily.collectAsState()
    val fontSize by viewModel.readerFontSize.collectAsState()
    val lineSpacing by viewModel.readerLineSpacing.collectAsState()
    var showTypographyPanel by remember { mutableStateOf(false) }

    val playlist by viewModel.ttsPlaylist.collectAsState()
    val currentIndex by viewModel.currentTtsArticleIndex.collectAsState()
    val hasActiveTrack = playlist.isNotEmpty() && currentIndex != -1

    // Trigger load of article body for Reader mode
    LaunchedEffect(url) {
        viewModel.loadArticleBody(url)
    }

    // Wait for the shared-element open animation to finish before running the (cheap, but not
    // free) "also covered by" lookup, so it never competes with that transition. Being a
    // LaunchedEffect keyed on url means it's cancelled outright if the user backs out or opens
    // a different article before the transition even settles.
    LaunchedEffect(url) {
        snapshotFlow { animatedVisibilityScope.transition.isRunning }.filter { !it }.first()
        viewModel.loadSimilarArticles(url)
    }

    // Article actions (Save / Share / Translate), shared by the byline row, the end-of-article row
    // and the Web View top bar so they behave identically everywhere.
    val saveArticle: () -> Unit = {
        article?.let {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            viewModel.openSaveToListSheet(it)
        }
    }
    val shareArticle: () -> Unit = {
        article?.let {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, it.title)
                putExtra(Intent.EXTRA_TEXT, ShareLinks.buildShareText(it.title, url))
            }
            context.startActivity(Intent.createChooser(shareIntent, "Share Article"))
        }
    }
    val showTranslateOption = !isLinkOnly && isAiEnabled && isTranslationEnabled &&
        (articleLanguage == null || articleLanguage != targetLang)
    val isTranslated = translatedTitle.isNotEmpty()
    val toggleTranslate: () -> Unit = {
        article?.let {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            if (isTranslated) {
                viewModel.clearTranslation()
            } else {
                val body = if (currentTab == "Web") "" else (articleBody.takeIf { b -> b.isNotBlank() } ?: it.description)
                viewModel.translateArticleText(it.title, body)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            // The article pane sits on the app's own background; a second gradient would seam.
            .then(if (embedded) Modifier else Modifier.background(bgBrush))
    ) {
        Column(
            modifier = Modifier
                // In the article pane the reading column keeps a comfortable measure however wide
                // the pane gets, centred in it.
                .then(if (embedded) Modifier.align(Alignment.TopCenter).widthIn(max = 760.dp) else Modifier)
                .fillMaxSize()
        ) {
            // Top Navigation Header
            // A Row (not an overlaid Box) so the Reader/Web toggle can never collide with the icons at large font scales.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Back Button (Start aligned). In the article pane it becomes a Close button that
                // returns the pane to its "Select a story" state.
                if (embedded) {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            viewModel.selectSplitArticle(null)
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close article",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                } else {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            navController.popBackStack()
                        },
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                
                Spacer(modifier = Modifier.weight(1f))

                // Reader / Web Switcher Tabs (Center aligned). Hidden for link-only sources.
                if (!isLinkOnly) Row(
                    modifier = Modifier
                        .clip(cornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .padding(4.dp)
                ) {
                    listOf("Reader", "Web View").forEach { tab ->
                        val isSelected = (tab == "Reader" && currentTab == "Reader") || (tab == "Web View" && currentTab == "Web")
                        val tabBg = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent
                        val tabColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        
                        Box(
                            modifier = Modifier
                                .clip(cornerShape(16.dp))
                                .background(tabBg)
                                .clickable { currentTab = if (tab == "Reader") "Reader" else "Web" }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tab,
                                maxLines = 1,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = tabColor
                            )
                        }
                    }
                }
                
                Spacer(modifier = Modifier.weight(1f))

                // Action Buttons Row (End aligned)
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (currentTab == "Web" && article != null) {
                        ArticleActionIcon(
                            icon = if (article.isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            label = if (article.isBookmarked) "Saved, edit collections" else "Save",
                            tint = if (article.isBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            onClick = saveArticle
                        )
                        ArticleActionIcon(
                            icon = Icons.Default.Share,
                            label = "Share",
                            tint = MaterialTheme.colorScheme.onSurface,
                            onClick = shareArticle
                        )
                    }
                    if (currentTab == "Reader") {
                        IconButton(onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            showTypographyPanel = !showTypographyPanel
                        }) {
                            Icon(
                                imageVector = Icons.Default.TextFields,
                                contentDescription = "Text Settings",
                                tint = if (showTypographyPanel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        article?.let { art ->
                            IconButton(onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                viewModel.addToTtsPlaylist(art)
                                viewModel.showInfoToast("Added to audio playlist", Icons.Default.PlaylistAdd)
                            }) {
                                Icon(
                                    imageVector = Icons.Filled.PlaylistAdd,
                                    contentDescription = "Queue in Playlist",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            if (currentTab == "Reader" && showTypographyPanel) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    shape = cornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.95f)
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Font Family", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                            Row {
                                listOf("Sans-Serif", "Serif").forEach { opt ->
                                    val isSel = (opt == "Sans-Serif" && fontFamily == "sans_serif") || (opt == "Serif" && fontFamily == "serif")
                                    FilterChip(
                                        selected = isSel,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            viewModel.updateReaderFontFamily(if (opt == "Serif") "serif" else "sans_serif")
                                        },
                                        label = { Text(opt, fontSize = 12.sp) },
                                        modifier = Modifier.padding(start = 4.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Text Size (${fontSize.toInt()}sp)", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        if (fontSize > 12f) viewModel.updateReaderFontSize(fontSize - 2f)
                                    },
                                    enabled = fontSize > 12f
                                ) {
                                    Text("A-", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                }
                                IconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        if (fontSize < 30f) viewModel.updateReaderFontSize(fontSize + 2f)
                                    },
                                    enabled = fontSize < 30f
                                ) {
                                    Text("A+", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Line Spacing", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                            Row {
                                listOf("1.2x" to 1.2f, "1.5x" to 1.5f, "1.8x" to 1.8f).forEach { (label, value) ->
                                    val isSel = lineSpacing == value
                                    FilterChip(
                                        selected = isSel,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            viewModel.updateReaderLineSpacing(value)
                                        },
                                        label = { Text(label, fontSize = 12.sp) },
                                        modifier = Modifier.padding(start = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val similarArticles by viewModel.similarArticlesForDetail.collectAsState()
            if (currentTab == "Reader" && similarArticles.isNotEmpty()) {
                var isExpanded by remember { mutableStateOf(false) }
                AnimatedVisibility(
                    visible = true,
                    enter = expandVertically(),
                    exit = shrinkVertically(),
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(cornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.95f))
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                                cornerShape(16.dp)
                            )
                            .animateContentSize()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { isExpanded = !isExpanded }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.LibraryBooks,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Also covered by ${similarArticles.size} other ${if (similarArticles.size == 1) "source" else "sources"}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                                )
                            }
                            Icon(
                                imageVector = if (isExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                contentDescription = "Toggle similar coverage",
                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        if (isExpanded) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 150.dp)
                                    .verticalScroll(rememberScrollState())
                                    .padding(bottom = 6.dp)
                            ) {
                                similarArticles.forEach { secArticle ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                isExpanded = false
                                                viewModel.selectArticleForDetail(secArticle)
                                                if (embedded) {
                                                    viewModel.selectSplitArticle(secArticle.link)
                                                } else {
                                                    val encodedUrl = java.net.URLEncoder.encode(secArticle.link, "UTF-8")
                                                    navController.navigate("detail_screen/$encodedUrl") {
                                                        popUpTo("detail_screen/{url}") { inclusive = true }
                                                    }
                                                }
                                            }
                                            .padding(horizontal = 16.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), CircleShape)
                                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = secArticle.sourceName,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = secArticle.title,
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Article Content Shell
            if (currentTab == "Reader") {
                if (article == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp)
                    ) {
                        TextSkeletonLoader()
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                    ) {
                        // Hero Thumbnail
                        val thumbnail = article.thumbnailUrl
                        val isGoogleLogo = thumbnail?.let {
                            it.contains("googleusercontent.com") || it.contains("gstatic.com") || it.contains("google.com")
                        } ?: false
                        val hasValidThumbnail = thumbnail != null && thumbnail != "failed" && !isGoogleLogo

                        if (hasValidThumbnail) {
                            with(sharedTransitionScope) {
                                // Same User-Agent header as the list/trending requests (some publishers
                                // block the default OkHttp UA), and a placeholderMemoryCacheKey pointing
                                // at whichever card this article was opened from (see the matching
                                // memoryCacheKey("thumb_${article.link}") in HomeScreen.kt) so the hero
                                // starts from that already-decoded bitmap instead of a blank/skeleton
                                // flash, then crossfades to this screen's higher-resolution decode.
                                val heroRequest = remember(thumbnail) {
                                    ImageRequest.Builder(context)
                                        .data(thumbnail)
                                        .headers(
                                            Headers.Builder()
                                                .add(
                                                    "User-Agent",
                                                    "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
                                                )
                                                .build()
                                        )
                                        .placeholderMemoryCacheKey("thumb_${article.link}")
                                        .crossfade(true)
                                        .build()
                                }
                                AsyncImage(
                                    model = heroRequest,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(240.dp)
                                        .padding(horizontal = 24.dp)
                                        .clip(cornerShape(24.dp))
                                        .sharedElement(
                                            rememberSharedContentState(key = "image_${article.link}"),
                                            animatedVisibilityScope = animatedVisibilityScope,
                                            clipInOverlayDuringTransition = remember { OverlayClip(RoundedCornerShape(24.dp)) }
                                        ),
                                    contentScale = ContentScale.Crop
                                )
                            }
                        } else {
                            with(sharedTransitionScope) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(200.dp)
                                        .padding(horizontal = 24.dp)
                                        .clip(cornerShape(24.dp))
                                        .sharedElement(
                                            rememberSharedContentState(key = "image_${article.link}"),
                                            animatedVisibilityScope = animatedVisibilityScope,
                                            clipInOverlayDuringTransition = remember { OverlayClip(RoundedCornerShape(24.dp)) }
                                        )
                                        .background(
                                            Brush.linearGradient(
                                                colors = listOf(Color(0xFF3B82F6), Color(0xFF10B981))
                                            )
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = article.sourceName,
                                        color = Color.White,
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        // Meta details
                        Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp)) {
                            Text(
                                text = article.category.uppercase(),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            // Title is intentionally not a sharedElement: only the image flies from its
                            // list position/size. The title just fades in with the rest of the screen
                            // (see the detail_screen enter/exit transitions in NavRoutes.kt) instead of
                            // interpolating between two very different font sizes/weights/families, which
                            // either reflows text every frame or pops visibly the instant it settles.
                            val titleSize = (fontSize * 1.3f).sp
                            Text(
                                text = translatedTitle.ifEmpty { article.title },
                                fontSize = titleSize,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                lineHeight = (fontSize * 1.3f * 1.25f).sp,
                                fontFamily = if (LocalBroadsheet.current) BroadsheetHeadlineFamily
                                else if (fontFamily == "serif") FontFamily(android.graphics.Typeface.SERIF) else FontFamily(android.graphics.Typeface.SANS_SERIF)
                            )

                            if (isAiEnabled && isSmartTagsEnabled && !article.tags.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    val tagsList = article.tags.split(",").map { it.trim() }.filter { it.isNotBlank() }
                                    tagsList.forEach { tag ->
                                        Text(
                                            text = tag,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                                                .clickable {
                                                    viewModel.setDynamicTagFilter(tag)
                                                    viewModel.selectCategory(tag)
                                                    // In the article pane the filtered list is already beside it.
                                                    if (!embedded) navController.popBackStack()
                                                }
                                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                val domain = getPublisherDomain(article.sourceName, article.sourceUrl, article.link)
                                PublisherAvatar(
                                    sourceName = article.sourceName,
                                    logoUrl = "https://www.google.com/s2/favicons?sz=64&domain=$domain",
                                    size = 32.dp
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = article.sourceName,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = formatPubDate(article.pubDate),
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "•",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = calculateReadingTime(article),
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                        )
                                    }
                                }
                                if (showTranslateOption) {
                                    if (isTranslationLoading) {
                                        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(20.dp),
                                                strokeWidth = 2.dp,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    } else {
                                        ArticleActionIcon(
                                            icon = Icons.Default.Translate,
                                            label = if (isTranslated) "Show original" else "Translate",
                                            tint = if (isTranslated) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                            onClick = toggleTranslate
                                        )
                                    }
                                }
                                ArticleActionIcon(
                                    icon = if (article.isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                    label = if (article.isBookmarked) "Saved, edit collections" else "Save",
                                    tint = if (article.isBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                    onClick = saveArticle
                                )
                                ArticleActionIcon(
                                    icon = Icons.Default.Share,
                                    label = "Share",
                                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                    onClick = shareArticle
                                )
                            }
                        }

                        // Audio Player controller card ("Listen to Article")
                        if (articleBody.isNotBlank() && articleBody != "Unable to parse article text. Please open in WebView to read the full story.") {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 8.dp),
                                shape = cornerShape(20.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { viewModel.speakArticle(article) }
                                        .padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = if (isTtsPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = "Listen",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (isTtsPlaying) "Pause Listening" else "Listen to Article",
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontSize = 14.sp
                                    )
                                }
                            }
                        }

                        // AI Summary Card
                        if (isAiEnabled && isSummaryEnabled && articleBody.isNotBlank() && articleBody != "Unable to parse article text. Please open in WebView to read the full story.") {
                            val aiSummaryState by viewModel.aiSummaryState.collectAsState()
                            
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 8.dp),
                                shape = cornerShape(24.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)
                                )
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Default.AutoAwesome,
                                                contentDescription = "AI",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "AI Key Insights",
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                fontSize = 14.sp
                                            )
                                        }
                                        
                                        // On-Device AI Badge
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
                                        ) {
                                            Text(
                                                text = "On-Device",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                    
                                    Spacer(modifier = Modifier.height(12.dp))

                                    val isGeminiOk = isGeminiSupported != false
                                    if (!isGeminiOk) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Surface(
                                                shape = cornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.error.copy(alpha = 0.05f),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(modifier = Modifier.padding(12.dp)) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Icon(
                                                            imageVector = Icons.Default.Warning,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.error,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(8.dp))
                                                        Text(
                                                            text = "Summary Unavailable",
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 12.sp,
                                                            color = MaterialTheme.colorScheme.error
                                                        )
                                                    }
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Text(
                                                        text = "AI insights require Gemini Nano (AICore), which is not available on this device. The standard article preview is shown below instead.",
                                                        fontSize = 11.sp,
                                                        lineHeight = 15.sp,
                                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                                                    )
                                                }
                                            }
                                            
                                            if (article != null && article.description.isNotBlank()) {
                                                Text(
                                                    text = "Standard RSS Preview",
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 12.sp,
                                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                                )
                                                Surface(
                                                    shape = cornerShape(12.dp),
                                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.03f),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Text(
                                                        text = android.text.Html.fromHtml(article.description, android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim(),
                                                        fontSize = 12.sp,
                                                        lineHeight = 17.sp,
                                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                                                        modifier = Modifier.padding(12.dp)
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        when (val state = aiSummaryState) {
                                            is AiSummaryState.Idle -> {
                                                Button(
                                                    onClick = {
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        viewModel.generateAiSummary(articleBody)
                                                    },
                                                    modifier = Modifier.fillMaxWidth(),
                                                    shape = cornerShape(16.dp),
                                                    colors = ButtonDefaults.buttonColors(
                                                        containerColor = MaterialTheme.colorScheme.primary
                                                    )
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.AutoAwesome,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Text("Generate Summary", fontWeight = FontWeight.Bold)
                                                }
                                            }
                                            is AiSummaryState.Loading -> {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                                    horizontalArrangement = Arrangement.Center,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(20.dp),
                                                        strokeWidth = 2.dp,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                    Spacer(modifier = Modifier.width(12.dp))
                                                    Text(
                                                        text = "Gemini is summarizing...",
                                                        fontSize = 13.sp,
                                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                                    )
                                                }
                                            }
                                            is AiSummaryState.DownloadingModel -> {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                                    horizontalArrangement = Arrangement.Center,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(20.dp),
                                                        strokeWidth = 2.dp,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                    Spacer(modifier = Modifier.width(12.dp))
                                                    Text(
                                                        text = "Initializing local AI model (this may take a while depending on your internet connection)...",
                                                        fontSize = 13.sp,
                                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                                    )
                                                }
                                            }
                                            is AiSummaryState.Success -> {
                                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    val rawSummary = state.summary
                                                    val bullets = rawSummary.split("\n")
                                                        .map { it.trim().removePrefix("*").removePrefix("-").removePrefix("•").trim() }
                                                        .filter { it.isNotBlank() }
                                                    
                                                    val context = LocalContext.current
                                                    val clipboardManager = androidx.compose.ui.platform.LocalClipboardManager.current
                                                    
                                                    if (bullets.isNotEmpty()) {
                                                        for (bullet in bullets) {
                                                            Row(
                                                                modifier = Modifier.fillMaxWidth(),
                                                                verticalAlignment = Alignment.Top
                                                            ) {
                                                                Surface(
                                                                    shape = CircleShape,
                                                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                                                                    modifier = Modifier
                                                                        .padding(top = 4.dp, end = 8.dp)
                                                                        .size(6.dp)
                                                                ) {}
                                                                Text(
                                                                    text = bullet,
                                                                    fontSize = 13.sp,
                                                                    lineHeight = 19.sp,
                                                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                                                                )
                                                            }
                                                        }
                                                    } else {
                                                        Text(
                                                            text = rawSummary,
                                                            fontSize = 13.sp,
                                                            lineHeight = 19.sp,
                                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                                                        )
                                                    }

                                                    // Action toolbar: Copy & Regenerate
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(top = 4.dp),
                                                        horizontalArrangement = Arrangement.End,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        TextButton(
                                                            onClick = {
                                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(bullets.joinToString("\n• ") { it }.let { if (it.isNotBlank()) "• $it" else rawSummary }))
                                                                viewModel.showInfoToast("Key takeaways copied", Icons.Default.Check)
                                                            },
                                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.ContentCopy,
                                                                contentDescription = "Copy",
                                                                modifier = Modifier.size(14.dp),
                                                                tint = MaterialTheme.colorScheme.primary
                                                            )
                                                            Spacer(modifier = Modifier.width(4.dp))
                                                            Text(
                                                                text = "Copy",
                                                                fontSize = 11.sp,
                                                                color = MaterialTheme.colorScheme.primary,
                                                                fontWeight = FontWeight.Medium
                                                            )
                                                        }
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        TextButton(
                                                            onClick = {
                                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                viewModel.generateAiSummary(articleBody)
                                                            },
                                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.Refresh,
                                                                contentDescription = "Regenerate",
                                                                modifier = Modifier.size(14.dp),
                                                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                                            )
                                                            Spacer(modifier = Modifier.width(4.dp))
                                                            Text(
                                                                text = "Regenerate",
                                                                fontSize = 11.sp,
                                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                                                fontWeight = FontWeight.Medium
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            is AiSummaryState.Error -> {
                                                Column(
                                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    val isPolicyCheck = state.message.contains("policy check", ignoreCase = true) || state.message.contains("safety", ignoreCase = true)
                                                    
                                                    Surface(
                                                        shape = cornerShape(12.dp),
                                                        color = if (isPolicyCheck) MaterialTheme.colorScheme.primary.copy(alpha = 0.05f) else MaterialTheme.colorScheme.error.copy(alpha = 0.05f),
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Column(modifier = Modifier.padding(12.dp)) {
                                                            Row(
                                                                modifier = Modifier.fillMaxWidth(),
                                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                                verticalAlignment = Alignment.CenterVertically
                                                            ) {
                                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                                    Icon(
                                                                        imageVector = if (isPolicyCheck) Icons.Default.Info else Icons.Default.Warning,
                                                                        contentDescription = null,
                                                                        tint = if (isPolicyCheck) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                                                        modifier = Modifier.size(16.dp)
                                                                    )
                                                                    Spacer(modifier = Modifier.width(8.dp))
                                                                    Text(
                                                                        text = if (isPolicyCheck) "On-Device Safety Guardrails" else "Summarization Notice",
                                                                        fontWeight = FontWeight.Bold,
                                                                        fontSize = 12.sp,
                                                                        color = if (isPolicyCheck) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                                                    )
                                                                }
                                                                
                                                                if (!isPolicyCheck) {
                                                                    TextButton(
                                                                        onClick = {
                                                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                            viewModel.generateAiSummary(articleBody)
                                                                        },
                                                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                                                    ) {
                                                                        Icon(
                                                                            imageVector = Icons.Default.Refresh,
                                                                            contentDescription = "Retry",
                                                                            modifier = Modifier.size(12.dp),
                                                                            tint = MaterialTheme.colorScheme.error
                                                                        )
                                                                        Spacer(modifier = Modifier.width(2.dp))
                                                                        Text(
                                                                            text = "Retry",
                                                                            fontSize = 10.sp,
                                                                            color = MaterialTheme.colorScheme.error,
                                                                            fontWeight = FontWeight.Bold
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                            Spacer(modifier = Modifier.height(4.dp))
                                                            Text(
                                                                text = if (isPolicyCheck) {
                                                                    "This article touches upon sensitive topics that trigger Gemini Nano's built-in local safety policies. We have provided the standard article preview below."
                                                                } else {
                                                                    state.message
                                                                },
                                                                fontSize = 11.sp,
                                                                lineHeight = 15.sp,
                                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                                                            )
                                                        }
                                                    }
                                                    
                                                    if (article != null && article.description.isNotBlank()) {
                                                        Text(
                                                            text = "Standard RSS Preview",
                                                            fontWeight = FontWeight.SemiBold,
                                                            fontSize = 12.sp,
                                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                                        )
                                                        
                                                        Surface(
                                                            shape = cornerShape(12.dp),
                                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.03f),
                                                            modifier = Modifier.fillMaxWidth()
                                                        ) {
                                                            Text(
                                                                text = android.text.Html.fromHtml(article.description, android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim(),
                                                                fontSize = 12.sp,
                                                                lineHeight = 17.sp,
                                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                                                                modifier = Modifier.padding(12.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Body text loader or formatted output
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 12.dp)
                        ) {
                            if (isLoadingBody) {
                                TextSkeletonLoader()
                            } else {
                                val rawBody = translatedBody.ifEmpty { articleBody }
                                val bodyToShow = if (rawBody.length < 150 || rawBody.startsWith("Failed to load")) {
                                    if (translatedBody.isNotEmpty()) rawBody else (article.description.takeIf { it.isNotBlank() } ?: rawBody)
                                } else {
                                    rawBody
                                }
                                
                                val showSuggestionBanner = (translatedBody.isEmpty() && (articleBody.length < 150 || articleBody.startsWith("Failed to load")))

                                val paragraphs = bodyToShow.split("\n\n").filter { it.isNotBlank() }
                                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                    if (translatedBody.isNotEmpty()) {
                                        Card(
                                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                            colors = CardDefaults.cardColors(
                                                containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                                            ),
                                            shape = cornerShape(12.dp),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Translate,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = "Automatically translated to your target language",
                                                    fontSize = 12.sp,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                        }
                                    }
                                    if (showSuggestionBanner) {
                                        Card(
                                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                            colors = CardDefaults.cardColors(
                                                containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                                            ),
                                            shape = cornerShape(16.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(16.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Info,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(24.dp)
                                                )
                                                Spacer(modifier = Modifier.width(12.dp))
                                                Text(
                                                    text = "Full-text parsing is restricted by this publisher. Tap 'Web View' above to read the complete article.",
                                                    fontSize = 13.sp,
                                                    lineHeight = 18.sp,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                        }
                                    }

                                    paragraphs.forEachIndexed { index, paragraph ->
                                        val isHighlighted = isTtsPlaying && index == ttsParagraphIndex
                                        val textColor = if (isHighlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                        val weight = if (isHighlighted) FontWeight.Bold else FontWeight.Normal
                                        val cardAlpha = if (isHighlighted) 0.1f else 0.0f

                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(MaterialTheme.colorScheme.primary.copy(alpha = cardAlpha))
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            val currentFont = if (LocalBroadsheet.current) {
                                if (fontFamily == "serif") BroadsheetBodyFamily else BroadsheetLabelFamily
                            } else if (fontFamily == "serif") FontFamily(android.graphics.Typeface.SERIF) else FontFamily(android.graphics.Typeface.SANS_SERIF)
                                            Text(
                                                text = paragraph,
                                                fontSize = fontSize.sp,
                                                lineHeight = (fontSize * lineSpacing).sp,
                                                fontFamily = currentFont,
                                                color = textColor,
                                                fontWeight = weight
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        
                        // Repeat the actions where a reader finishes and decides to save or share.
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = saveArticle) {
                                Icon(
                                    if (article.isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(if (article.isBookmarked) "Saved" else "Save")
                            }
                            TextButton(onClick = shareArticle) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Share")
                            }
                        }
                        // The mini player floats over the list pane in the two-pane layout.
                        val bottomSpacerHeight = if (hasActiveTrack && !embedded) 120.dp else 32.dp
                        Spacer(modifier = Modifier.height(bottomSpacerHeight))
                    }
                }
            } else {
                // In-App WebView Layout
                var isWebViewLoading by remember { mutableStateOf(true) }
                var webViewError by remember { mutableStateOf<String?>(null) }
                val secureUrl = remember(url) {
                    UrlSecurityValidator.normalizeToHttps(url) ?: url
                }
                val isOnline by NetworkMonitor.observe(context).collectAsState(initial = NetworkMonitor.isOnline(context))
                // Bumping this key recreates the WebView, which reloads the page.
                var reloadKey by remember { mutableStateOf(0) }
                // 0..100 from WebChromeClient; used to detect a page that never starts arriving.
                var webProgress by remember { mutableStateOf(0) }
                val retryLoad = {
                    webViewError = null
                    isWebViewLoading = true
                    webProgress = 0
                    reloadKey++
                }
                // WebView only reports an error when the network fails fast. With no real connection
                // behind a VPN, or a black-holed network, requests just hang and no error ever fires
                // (a spinner forever). If nothing has arrived after 20 s, show the failure state.
                LaunchedEffect(reloadKey) {
                    delay(20_000)
                    if (webViewError == null && webProgress < 15) {
                        webViewError = "load_timeout"
                        isWebViewLoading = false
                    }
                }
                // Reload automatically when the connection comes back after a failed load.
                LaunchedEffect(isOnline) {
                    if (isOnline && webViewError != null) retryLoad()
                }
                // There is no address bar, so name the site actually on screen. It follows committed
                // navigations only, so a page still loading cannot put its name over the old one.
                var pageUrl by remember { mutableStateOf(secureUrl) }
                val pageHost = remember(pageUrl) { pageUrl.toHttpUrlOrNull() }
                if (pageHost != null) {
                    val host = pageHost.host.removePrefix("www.")
                    Text(
                        text = if (pageHost.isHttps) host else "Not secure · $host",
                        fontSize = 12.sp,
                        maxLines = 1,
                        // Keep the end of a long host visible: it holds the real domain.
                        overflow = TextOverflow.StartEllipsis,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
                // weight(1f) + clipToBounds keep the page strictly below the header: the WebView is
                // given exactly the space left under it and can never paint over the top bar.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clipToBounds()
                ) {
                    if (webViewError != null) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isOnline) Icons.Default.CloudOff else Icons.Default.WifiOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(20.dp))
                            Text(
                                text = if (isOnline) "Couldn't load this page" else "You're offline",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = if (isOnline) {
                                    "The site may be slow or unavailable, or your connection (or VPN) isn't passing traffic. Check it and try again."
                                } else {
                                    "Connect to the internet to read this article on the publisher's website. It will load automatically once you're back online."
                                },
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(24.dp))
                            Button(onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                retryLoad()
                            }) {
                                Text("Try again")
                            }
                        }
                    } else key(reloadKey) {
                        AndroidView(
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    webViewClient = object : WebViewClient() {
                                        override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                            super.onPageStarted(view, url, favicon)
                                            isWebViewLoading = true
                                            webViewError = null
                                        }
                                        override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                            super.doUpdateVisitedHistory(view, url, isReload)
                                            if (url != null) pageUrl = url
                                        }
                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            super.onPageFinished(view, url)
                                            isWebViewLoading = false
                                        }
                                        override fun onReceivedError(
                                            view: WebView?,
                                            errorCode: Int,
                                            description: String?,
                                            failingUrl: String?
                                        ) {
                                            super.onReceivedError(view, errorCode, description, failingUrl)
                                            isWebViewLoading = false
                                            // The raw error text (e.g. net::ERR_...) is not shown to readers.
                                            webViewError = description ?: "load_failed"
                                        }

                                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                            val targetUrl = request?.url?.toString() ?: return false
                                            val scheme = request.url?.scheme?.lowercase() ?: return false
                                            // Block non-http/https schemes (javascript:, file:, intent:, etc.)
                                            if (scheme != "http" && scheme != "https") {
                                                return true
                                            }
                                            // Let the WebView handle http/https navigation normally
                                            return false
                                        }
                                    }
                                    webChromeClient = object : WebChromeClient() {
                                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                            webProgress = newProgress
                                        }
                                    }
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.allowFileAccess = false
                                    settings.allowContentAccess = false
                                    loadUrl(secureUrl)
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    
                    if (isWebViewLoading) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter)
                                .height(3.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = Color.Transparent
                        )
                    }
                }
            }
        }

        // Save to List Sheet
        val saveToListArticle by viewModel.articleForSaveToListSheet.collectAsState()
        saveToListArticle?.let { art ->
            SaveToListBottomSheet(
                article = art,
                viewModel = viewModel,
                onDismiss = { viewModel.closeSaveToListSheet() }
            )
        }
    }
}

@Composable
private fun ArticleActionIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick) {
        Icon(imageVector = icon, contentDescription = label, tint = tint)
    }
}
