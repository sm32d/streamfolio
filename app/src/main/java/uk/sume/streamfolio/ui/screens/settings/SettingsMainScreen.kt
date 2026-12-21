package uk.sume.streamfolio.ui.screens.settings

import uk.sume.streamfolio.ui.theme.cornerShape

import uk.sume.streamfolio.ui.theme.onContentColor

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import uk.sume.streamfolio.ui.components.CardDivider
import uk.sume.streamfolio.ui.components.SectionLabel
import uk.sume.streamfolio.ui.components.SettingsCard
import uk.sume.streamfolio.ui.components.SettingsRow
import uk.sume.streamfolio.ui.components.StreamFolioRadioCard
import uk.sume.streamfolio.ui.theme.getThemeBackgroundBrush
import uk.sume.streamfolio.ui.viewmodel.NewsViewModel
import java.net.URLEncoder

/** One searchable setting. [route] is the settings sub-screen that hosts it. */
private data class SettingsSearchEntry(
    val title: String,
    val subtitle: String,
    val screen: String,
    val route: String,
    val icon: ImageVector,
    val keywords: String = "",
    // Set for entries that open a web page or mail app instead of a Settings screen.
    val url: String? = null
)

private val settingsSearchIndex = listOf(
    SettingsSearchEntry("Source region / country", "Which country's news you see", "Preferences", "settings_preferences", Icons.Default.Language, "region country location language locale"),
    SettingsSearchEntry("Keep articles for", "How long articles are kept", "Preferences", "settings_preferences", Icons.Default.History, "retention keep delete cache offline storage"),
    SettingsSearchEntry("Group similar stories", "Merge duplicate stories", "Preferences", "settings_preferences", Icons.Default.Layers, "duplicate grouping cluster"),
    SettingsSearchEntry("Dynamic colours", "Material You wallpaper colours", "Preferences", "settings_preferences", Icons.Default.Palette, "theme colour color material you wallpaper dark"),
    SettingsSearchEntry("Swipe actions", "Choose what swiping a card does", "Swipe Gestures", "settings_gestures", Icons.Default.Swipe, "gesture bookmark read left right"),
    SettingsSearchEntry("Categories", "Turn news topics on or off", "Manage Content & Sources", "settings_categories", Icons.Default.List, "topics curated feeds sports business world"),
    SettingsSearchEntry("Reorder category tabs", "Change tab order on Home", "Manage Content & Sources", "settings_reorder", Icons.Default.Sort, "order position priority tabs"),
    SettingsSearchEntry("Default feed providers", "Enable or disable publishers", "Manage Content & Sources", "settings_providers", Icons.Default.Apps, "publishers sources newspapers"),
    SettingsSearchEntry("Add a custom RSS feed", "Follow any site by its feed URL", "Custom RSS Feeds", "settings_feeds", Icons.Default.RssFeed, "rss atom add url publisher private"),
    SettingsSearchEntry("Export settings", "Save a JSON backup", "Backup & Restore", "settings_backup", Icons.Default.Backup, "backup json save"),
    SettingsSearchEntry("Import settings", "Restore from a JSON backup", "Backup & Restore", "settings_backup", Icons.Default.Backup, "restore json load"),
    SettingsSearchEntry("Import or export OPML", "Move your feed list between apps", "Backup & Restore", "settings_backup", Icons.Default.Backup, "opml subscriptions outline"),
    SettingsSearchEntry("On-device AI", "Run AI on this phone only", "AI Services & Preferences", "settings_ai", Icons.Default.AutoAwesome, "gemini nano private offline privacy"),
    SettingsSearchEntry("Offline translation", "Translate foreign-language articles", "AI Services & Preferences", "settings_ai", Icons.Default.Translate, "language pack target"),
    SettingsSearchEntry("Key takeaways", "Three-point article summaries", "AI Services & Preferences", "settings_ai", Icons.Default.AutoAwesome, "summary insights smart tags"),
    SettingsSearchEntry("Privacy Policy", "How StreamFolio treats your data", "Legal", "", Icons.Default.PrivacyTip, "privacy data tracking telemetry gdpr personal", "https://streamfolio.sume.uk/privacy.html"),
    SettingsSearchEntry("Terms of Service", "The rules for using the app", "Legal", "", Icons.Default.Description, "terms conditions tos legal agreement", "https://streamfolio.sume.uk/terms.html"),
    SettingsSearchEntry("Open-source licences", "GPL v3.0 and the libraries we use", "About", "settings_licences", Icons.Default.Code, "license licence gpl source code github libraries third party legal"),
    SettingsSearchEntry("Contact Us", "Email feedback or support", "About", "", Icons.Default.Email, "email feedback support help bug", "mailto:sfolio@sume.uk"),
    SettingsSearchEntry("Help & guide", "Every screen explained", "About", "", Icons.AutoMirrored.Filled.MenuBook, "help guide manual how to docs support", "https://streamfolio.sume.uk/guide.html")
)

@Composable
fun SettingsMainScreen(navController: NavController, viewModel: NewsViewModel) {
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val bgBrush = getThemeBackgroundBrush()

    // Two-pane layout: rows select their screen into the pane beside the list instead of navigating.
    val splitSettingsRoute by viewModel.splitSettingsRoute.collectAsState()
    val inSplit = viewModel.isSplitSettingsActive
    fun openSettings(route: String) {
        if (inSplit) viewModel.selectSplitSettings(route) else navController.navigate(route)
    }
    fun isOpen(vararg routes: String) = inSplit && splitSettingsRoute in routes
    fun openWebLink(url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            viewModel.showInfoToast("Could not open link", Icons.Default.Info)
        }
    }

    var searchQuery by remember { mutableStateOf("") }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    var versionTapCount by remember { mutableIntStateOf(0) }
    var lastVersionTapTime by remember { mutableLongStateOf(0L) }
    var showDjEasterEgg by remember { mutableStateOf(false) }
    var djBroadcastText by remember { mutableStateOf("") }
    var currentBroadcastArticleUrl by remember { mutableStateOf<String?>(null) }
    val articles by viewModel.articles.collectAsState()
    val isTtsPlaying by viewModel.ttsHelper.isPlaying.collectAsState()

    val spinNextDjHeadline = remember(articles) {
        {
            val intros = listOf(
                "Now spinning on 99.9 FM: ",
                "Coming up next on StreamFolio FM: ",
                "This just in: ",
                "In the headlines right now: ",
                "We've got a big one for you: ",
                "Here's what's trending: ",
                "Your next story: ",
                "Breaking news coming your way: ",
                "Let's get into this one: ",
                "This one's a big deal: "
            )
            val attributions = listOf(
                "From %s.",
                "Courtesy of %s.",
                "Straight from %s.",
                "Reported by %s.",
                "via %s."
            )
            val transitions = listOf(
                "Alright, let's get into this...",
                "Moving on...",
                "And now for something different...",
                "In other news...",
                "Stay with us for this one...",
                "You won't want to miss this..."
            )
            val quips = listOf(
                "You won't want to miss this one.",
                "This is a big deal.",
                "Stay locked in.",
                "This one's got people talking.",
                "A lot of buzz around this one."
            )

            val validArticles = articles.filter { it.title.isNotBlank() }
            if (validArticles.isNotEmpty()) {
                val randomArt = validArticles.random()
                val useIntro = (0..9).random() < 7
                val useAttribution = (0..9).random() < 6
                val useTransition = (0..9).random() < 2
                val useQuip = !useTransition && (0..9).random() < 2

                val parts = mutableListOf<String>()
                if (useTransition) parts.add(transitions.random())
                if (useIntro) parts.add(intros.random())
                parts.add(randomArt.title)
                if (useAttribution) parts.add(attributions.random().format(randomArt.sourceName))
                else if (useQuip) parts.add(quips.random())

                val textToSay = parts.joinToString(" ")
                djBroadcastText = textToSay
                currentBroadcastArticleUrl = randomArt.link
                viewModel.ttsHelper.speakDjBroadcast(textToSay)
            } else {
                val fallbackText = "Spinning hot news tracks! StreamFolio is operating at peak frequency!"
                djBroadcastText = fallbackText
                currentBroadcastArticleUrl = null
                viewModel.ttsHelper.speakDjBroadcast(fallbackText)
            }
        }
    }

    DisposableEffect(showDjEasterEgg) {
        if (showDjEasterEgg) {
            viewModel.ttsHelper.onDjUtteranceCompleted = {
                spinNextDjHeadline()
            }
        } else {
            viewModel.ttsHelper.onDjUtteranceCompleted = null
        }
        onDispose {
            viewModel.ttsHelper.onDjUtteranceCompleted = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 120.dp)
                .then(
                    if (showDjEasterEgg && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                        Modifier.blur(16.dp)
                    } else {
                        Modifier
                    }
                )
        ) {
            // Header
            Text(
                text = "Settings",
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 24.dp, bottom = 8.dp)
            )
            Text(
                text = "Customise your StreamFolio experience.",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                modifier = Modifier.padding(bottom = 20.dp)
            )

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = cornerShape(28.dp),
                placeholder = { Text("Search settings") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() })
            )
            Spacer(modifier = Modifier.height(24.dp))

            if (searchQuery.isNotBlank()) {
                val q = searchQuery.trim().lowercase()
                val results = settingsSearchIndex.filter { entry ->
                    entry.title.lowercase().contains(q) ||
                        entry.subtitle.lowercase().contains(q) ||
                        entry.keywords.lowercase().contains(q) ||
                        entry.screen.lowercase().contains(q)
                }
                if (results.isEmpty()) {
                    Text(
                        text = "No settings match \"${searchQuery.trim()}\". Try a word like region, translation or backup.",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                } else {
                    SettingsCard {
                        results.forEachIndexed { index, entry ->
                            if (index > 0) CardDivider()
                            SettingsRow(
                                icon = entry.icon,
                                iconBg = MaterialTheme.colorScheme.primary,
                                title = entry.title,
                                subtitle = "${entry.screen} · ${entry.subtitle}",
                                selected = entry.url == null && isOpen(entry.route),
                                external = entry.url != null,
                                onClick = {
                                    focusManager.clearFocus()
                                    val url = entry.url
                                    if (url != null) openWebLink(url) else openSettings(entry.route)
                                }
                            )
                        }
                    }
                }
            } else {
            // Section: Personalisation
            SectionLabel("Personalisation")
            Spacer(modifier = Modifier.height(10.dp))
            SettingsCard {
                SettingsRow(
                    icon = Icons.Default.Tune,
                    iconBg = MaterialTheme.colorScheme.primary,
                    title = "Preferences",
                    subtitle = "Language & region for your news feed",
                    selected = isOpen("settings_preferences"),
                    onClick = { openSettings("settings_preferences") }
                )
                CardDivider()
                SettingsRow(
                    icon = Icons.Default.Swipe,
                    iconBg = MaterialTheme.colorScheme.primary,
                    title = "Swipe Gestures",
                    subtitle = "Customise left & right swipe actions",
                    selected = isOpen("settings_gestures"),
                    onClick = { openSettings("settings_gestures") }
                )
                CardDivider()
                SettingsRow(
                    icon = Icons.Default.AutoAwesome,
                    iconBg = MaterialTheme.colorScheme.primary,
                    title = "AI Services & Preferences",
                    subtitle = "Translation, summaries and tags on this phone",
                    selected = isOpen("settings_ai"),
                    onClick = { openSettings("settings_ai") }
                )
            }

            Spacer(modifier = Modifier.height(32.dp))

            // Section: Data Management
            SectionLabel("Data Management")
            Spacer(modifier = Modifier.height(10.dp))
            SettingsCard {
                SettingsRow(
                    icon = Icons.Default.List,
                    iconBg = MaterialTheme.colorScheme.primary,
                    title = "Manage Content & Sources",
                    subtitle = "Choose topics, publishers and tab order",
                    selected = isOpen("settings_categories", "settings_reorder", "settings_providers"),
                    onClick = { openSettings("settings_categories") }
                )
                CardDivider()
                SettingsRow(
                    icon = Icons.Default.RssFeed,
                    iconBg = MaterialTheme.colorScheme.primary,
                    title = "Custom RSS Feeds",
                    subtitle = "Add and manage private RSS publishers",
                    selected = isOpen("settings_feeds"),
                    onClick = { openSettings("settings_feeds") }
                )
                CardDivider()
                SettingsRow(
                    icon = Icons.Default.Backup,
                    iconBg = MaterialTheme.colorScheme.primary,
                    title = "Backup & Restore",
                    subtitle = "Import/export feeds and settings backup",
                    selected = isOpen("settings_backup"),
                    onClick = { openSettings("settings_backup") }
                )
            }

            Spacer(modifier = Modifier.height(32.dp))

            // Section: About
            SectionLabel("About")
            Spacer(modifier = Modifier.height(10.dp))
            SettingsCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cornerShape(16.dp))
                        .clickable {
                            val now = System.currentTimeMillis()
                            if (now - lastVersionTapTime < 600) {
                                versionTapCount++
                            } else {
                                versionTapCount = 1
                            }
                            lastVersionTapTime = now
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)

                            if (versionTapCount == 3) {
                                viewModel.showInfoToast("2 more taps for StreamFolio FM...", Icons.Default.Radio)
                            } else if (versionTapCount == 4) {
                                viewModel.showInfoToast("1 more tap for StreamFolio FM!", Icons.Default.Radio)
                            } else if (versionTapCount >= 5) {
                                versionTapCount = 0
                                showDjEasterEgg = true
                                currentBroadcastArticleUrl = null
                                val introLine = "Yo! You're locked into StreamFolio FM 99.9! All the top headlines, zero noise. Stay tuned!"
                                djBroadcastText = introLine
                                viewModel.ttsHelper.speakDjBroadcast(introLine)
                            }
                        }
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // The app's own mark (same tile as the onboarding welcome step), not a gear.
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(cornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.RssFeed,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.onContentColor(),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(
                            text = "StreamFolio",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Version 1.6.0 · Free forever",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                        )
                    }
                }
                CardDivider()
                SettingsRow(
                    icon = Icons.Default.Email,
                    iconBg = MaterialTheme.colorScheme.primary,
                    title = "Contact Us",
                    subtitle = "sfolio@sume.uk",
                    onClick = {
                        try {
                            val intent = Intent(Intent.ACTION_SENDTO).apply {
                                data = Uri.parse("mailto:sfolio@sume.uk")
                                putExtra(Intent.EXTRA_SUBJECT, "StreamFolio Feedback")
                            }
                            context.startActivity(intent)
                        } catch (e: Exception) {
                            viewModel.showInfoToast("Could not open mail app", Icons.Default.Email)
                        }
                    }
                )
                CardDivider()
                SettingsRow(
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    iconBg = MaterialTheme.colorScheme.primary,
                    title = "Help & guide",
                    subtitle = "Every screen explained",
                    external = true,
                    onClick = { openWebLink("https://streamfolio.sume.uk/guide.html") }
                )
                CardDivider()
                SettingsRow(
                    icon = Icons.Default.Code,
                    iconBg = MaterialTheme.colorScheme.primary,
                    title = "Open-source licences",
                    subtitle = "StreamFolio is GPL v3.0 · libraries we use",
                    selected = isOpen("settings_licences"),
                    onClick = { openSettings("settings_licences") }
                )
            }

            Spacer(modifier = Modifier.height(32.dp))

            // Section: Legal
            SectionLabel("Legal")
            Spacer(modifier = Modifier.height(10.dp))
            SettingsCard {
                SettingsRow(
                    icon = Icons.Default.PrivacyTip,
                    iconBg = MaterialTheme.colorScheme.primary,
                    title = "Privacy Policy",
                    subtitle = "How StreamFolio treats your data",
                    external = true,
                    onClick = { openWebLink("https://streamfolio.sume.uk/privacy.html") }
                )
                CardDivider()
                SettingsRow(
                    icon = Icons.Default.Description,
                    iconBg = MaterialTheme.colorScheme.primary,
                    title = "Terms of Service",
                    subtitle = "The rules for using the app",
                    external = true,
                    onClick = { openWebLink("https://streamfolio.sume.uk/terms.html") }
                )
            }

            Spacer(modifier = Modifier.height(28.dp))
            SectionLabel("More from SuMe")
            Spacer(modifier = Modifier.height(10.dp))

            // No network request here: the tile is a local icon, so opening Settings contacts nobody.
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { openWebLink("https://www.thejoblog.com") },
                shape = cornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(cornerShape(12.dp))
                            .background(Color.White)
                            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), cornerShape(12.dp))
                            .padding(4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        androidx.compose.foundation.Image(
                            painter = androidx.compose.ui.res.painterResource(uk.sume.streamfolio.R.drawable.joblog_logo),
                            contentDescription = "The Job Log logo",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "The Job Log",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Track job applications, interviews and follow-ups.",
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            } // end: searchQuery.isBlank()
        }

        // Dim Scrim Backdrop with Tap-to-Dismiss
        AnimatedVisibility(
            visible = showDjEasterEgg,
            enter = fadeIn(animationSpec = tween(300)),
            exit = fadeOut(animationSpec = tween(300)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.35f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        viewModel.ttsHelper.onDjUtteranceCompleted = null
                        viewModel.ttsHelper.stop()
                        showDjEasterEgg = false
                        currentBroadcastArticleUrl = null
                    }
            )
        }

        AnimatedVisibility(
            visible = showDjEasterEgg,
            enter = fadeIn(animationSpec = tween(300)) + slideInVertically(
                initialOffsetY = { it },
                animationSpec = tween(400)
            ),
            exit = fadeOut(animationSpec = tween(300)) + slideOutVertically(
                targetOffsetY = { it },
                animationSpec = tween(400)
            ),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = 92.dp)
        ) {
            StreamFolioRadioCard(
                activeBroadcastText = djBroadcastText,
                isPlaying = isTtsPlaying,
                currentArticleUrl = currentBroadcastArticleUrl,
                onOpenArticle = {
                    currentBroadcastArticleUrl?.let { url ->
                        viewModel.ttsHelper.onDjUtteranceCompleted = null
                        viewModel.ttsHelper.stop()
                        showDjEasterEgg = false
                        val encodedUrl = URLEncoder.encode(url, "UTF-8")
                        navController.navigate("detail_screen/$encodedUrl")
                    }
                },
                onTuneOff = {
                    viewModel.ttsHelper.onDjUtteranceCompleted = null
                    viewModel.ttsHelper.stop()
                    showDjEasterEgg = false
                }
            )
        }
    }
}
