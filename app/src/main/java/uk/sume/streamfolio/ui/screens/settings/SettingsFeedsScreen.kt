package uk.sume.streamfolio.ui.screens.settings

import uk.sume.streamfolio.ui.theme.onContentColor

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import uk.sume.streamfolio.data.model.CustomFeed
import uk.sume.streamfolio.ui.components.CardDivider
import uk.sume.streamfolio.ui.components.AppBottomSheet
import uk.sume.streamfolio.ui.components.ConfirmationModalSheet
import uk.sume.streamfolio.ui.components.PublisherAvatar
import uk.sume.streamfolio.ui.components.SettingsCard
import uk.sume.streamfolio.ui.components.SubPageTopBar
import uk.sume.streamfolio.ui.theme.getThemeBackgroundBrush
import uk.sume.streamfolio.ui.viewmodel.NewsViewModel
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import uk.sume.streamfolio.util.UrlSecurityValidator

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsFeedsScreen(navController: NavController, viewModel: NewsViewModel) {
    val customFeeds by viewModel.customFeeds.collectAsState()

    var showAddSheet by remember { mutableStateOf(false) }
    var feedToEdit by remember { mutableStateOf<CustomFeed?>(null) }
    var feedToDelete by remember { mutableStateOf<CustomFeed?>(null) }
    var selectedListCategory by remember { mutableStateOf("All") }

    // State for Adding Feed
    var addTitle by remember { mutableStateOf("") }
    var addUrl by remember { mutableStateOf("") }
    var addCategory by remember { mutableStateOf("") }
    var addUrlTouched by remember { mutableStateOf(false) }

    // State for Editing Feed
    var editTitle by remember { mutableStateOf("") }
    var editUrl by remember { mutableStateOf("") }
    var editCategory by remember { mutableStateOf("") }
    var editUrlTouched by remember { mutableStateOf(false) }

    LaunchedEffect(feedToEdit) {
        feedToEdit?.let {
            editTitle = it.title
            editUrl = it.url
            editCategory = it.category
            editUrlTouched = false
        }
    }

    val context = LocalContext.current
    val bgBrush = getThemeBackgroundBrush()

    // Add Custom Feed Sheet
    if (showAddSheet) {
        AppBottomSheet(
            onDismissRequest = {
                showAddSheet = false
                addTitle = ""; addUrl = ""; addCategory = ""; addUrlTouched = false
            },
            title = "Add New Feed",
            icon = Icons.Default.Add,
            scrollable = true,
            imePadding = true
        ) { dismiss ->
            FeedFormFields(
                title = addTitle, onTitleChange = { addTitle = it },
                url = addUrl, onUrlChange = { addUrl = it },
                category = addCategory, onCategoryChange = { addCategory = it },
                showUrlError = addUrlTouched && !isValidFeedUrl(addUrl),
                onUrlFocusLost = { if (addUrl.isNotBlank()) addUrlTouched = true }
            )

            Spacer(modifier = Modifier.height(24.dp))

            val canAdd = addTitle.isNotBlank() && addUrl.isNotBlank() && addCategory.isNotBlank()
            Button(
                onClick = {
                    val safeUrl = UrlSecurityValidator.sanitizeUrl(addUrl.trim(), requireHttps = true)
                    if (safeUrl == null) {
                        addUrlTouched = true
                        return@Button
                    }
                    viewModel.addCustomRssFeed(
                        title = addTitle.trim(),
                        url = safeUrl,
                        category = addCategory.trim()
                    )
                    showAddSheet = false
                    addTitle = ""; addUrl = ""; addCategory = ""; addUrlTouched = false
                },
                enabled = canAdd,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text("Add Feed", fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(
                onClick = { dismiss {} },
                modifier = Modifier.fillMaxWidth().height(44.dp)
            ) {
                Text("Cancel", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
            }
        }
    }

    // Edit Custom Feed Sheet
    if (feedToEdit != null) {
        val originalFeed = feedToEdit!!
        AppBottomSheet(
            onDismissRequest = { feedToEdit = null },
            title = "Edit Feed",
            icon = Icons.Default.Edit,
            scrollable = true,
            imePadding = true
        ) { dismiss ->
            FeedFormFields(
                title = editTitle, onTitleChange = { editTitle = it },
                url = editUrl, onUrlChange = { editUrl = it },
                category = editCategory, onCategoryChange = { editCategory = it },
                showUrlError = editUrlTouched && !isValidFeedUrl(editUrl),
                onUrlFocusLost = { if (editUrl.isNotBlank()) editUrlTouched = true }
            )

            Spacer(modifier = Modifier.height(24.dp))

            val canSave = editTitle.isNotBlank() && editUrl.isNotBlank() && editCategory.isNotBlank()
            Button(
                onClick = {
                    val safeUrl = UrlSecurityValidator.sanitizeUrl(editUrl.trim(), requireHttps = true)
                    if (safeUrl == null) {
                        editUrlTouched = true
                        return@Button
                    }
                    val updatedFeed = originalFeed.copy(
                        title = editTitle.trim(),
                        url = safeUrl,
                        category = editCategory.trim()
                    )
                    viewModel.updateCustomRssFeed(updatedFeed)
                    feedToEdit = null
                },
                enabled = canSave,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text("Save Changes", fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(
                onClick = { dismiss {} },
                modifier = Modifier.fillMaxWidth().height(44.dp)
            ) {
                Text("Cancel", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
            }
        }
    }

    // Delete Confirmation Dialog
    if (feedToDelete != null) {
        val targetFeed = feedToDelete!!
        ConfirmationModalSheet(
            title = "Delete Feed",
            message = "Are you sure you want to unsubscribe from \"${targetFeed.title}\"?",
            icon = Icons.Default.Delete,
            primaryButtonText = "Delete Feed",
            primaryButtonColor = MaterialTheme.colorScheme.error,
            onPrimaryClick = {
                viewModel.removeCustomRssFeed(targetFeed)
                feedToDelete = null
            },
            secondaryButtonText = "Cancel",
            onSecondaryClick = { feedToDelete = null },
            onDismiss = { feedToDelete = null }
        )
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
                .padding(horizontal = 24.dp)
        ) {
            SubPageTopBar(
                title = "Custom RSS Feeds",
                onBack = { navController.popBackStack() },
                trailingContent = {
                    // With no feeds the empty state already carries the one Add action; avoid a duplicate.
                    if (customFeeds.isNotEmpty()) {
                        IconButton(
                            onClick = { showAddSheet = true },
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f))
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "Add Feed",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            )

            Spacer(modifier = Modifier.height(20.dp))


            // Custom feeds list / empty state
            if (customFeeds.isNotEmpty()) {
                Text(
                    text = "ACTIVE FEEDS  ·  ${customFeeds.size}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                val categories = remember(customFeeds) {
                    listOf("All") + customFeeds.map { it.category }.distinct().sorted()
                }
                
                if (!categories.contains(selectedListCategory)) {
                    selectedListCategory = "All"
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    categories.forEach { category ->
                        val isSelected = category == selectedListCategory
                        Surface(
                            modifier = Modifier.clickable { selectedListCategory = category },
                            shape = RoundedCornerShape(20.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            border = BorderStroke(1.dp, if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (category != "All") {
                                    Icon(
                                        imageVector = getCategoryIcon(category),
                                        contentDescription = null,
                                        tint = if (isSelected) MaterialTheme.colorScheme.primary.onContentColor() else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                }
                                Text(
                                    text = category,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary.onContentColor() else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                                )
                            }
                        }
                    }
                }

                val filteredFeeds = remember(customFeeds, selectedListCategory) {
                    if (selectedListCategory == "All") customFeeds
                    else customFeeds.filter { it.category == selectedListCategory }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 120.dp)
                ) {
                    SettingsCard {
                        filteredFeeds.forEachIndexed { index, feed ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                    PublisherAvatar(sourceName = feed.title, url = feed.url, size = 40.dp)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(feed.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                        Text(
                                            feed.url,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = getCategoryIcon(feed.category),
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = feed.category,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { feedToEdit = feed }) {
                                        Icon(Icons.Default.Edit, "Edit Feed", tint = MaterialTheme.colorScheme.primary)
                                    }
                                    IconButton(onClick = { feedToDelete = feed }) {
                                        Icon(Icons.Default.Delete, "Delete Feed", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                            if (index < filteredFeeds.lastIndex) CardDivider()
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(bottom = 80.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 32.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.RssFeed,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(20.dp))
                        Text(
                            text = "No custom feeds yet",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Add an RSS feed and it appears as its own tab on the Home screen.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                            textAlign = TextAlign.Center,
                            lineHeight = 18.sp
                        )
                        Spacer(modifier = Modifier.height(28.dp))
                        Button(
                            onClick = { showAddSheet = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Add a feed", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

private fun getCategoryIcon(category: String): ImageVector {
    return when (category.lowercase()) {
        "top stories" -> Icons.Default.Star
        "world" -> Icons.Default.Public
        "business" -> Icons.Default.BusinessCenter
        "technology", "tech" -> Icons.Default.Memory
        "science" -> Icons.Default.Science
        "sports" -> Icons.Default.SportsBasketball
        "health" -> Icons.Default.MedicalServices
        "entertainment" -> Icons.Default.Movie
        else -> Icons.Default.RssFeed
    }
}

/** Valid when the trimmed value is an https URL the app accepts. */
private fun isValidFeedUrl(url: String): Boolean =
    UrlSecurityValidator.sanitizeUrl(url.trim(), requireHttps = true) != null

/** Shared Name / URL / Tab-label fields for the Add and Edit feed sheets, with inline URL validation. */
@Composable
private fun FeedFormFields(
    title: String,
    onTitleChange: (String) -> Unit,
    url: String,
    onUrlChange: (String) -> Unit,
    category: String,
    onCategoryChange: (String) -> Unit,
    showUrlError: Boolean,
    onUrlFocusLost: () -> Unit
) {
    var urlHadFocus by remember { mutableStateOf(false) }
    val fieldColors = OutlinedTextFieldDefaults.colors(focusedBorderColor = MaterialTheme.colorScheme.primary)

    OutlinedTextField(
        value = title,
        onValueChange = onTitleChange,
        label = { Text("Feed name") },
        placeholder = { Text("e.g. Wired Tech") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = fieldColors,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next)
    )
    Spacer(modifier = Modifier.height(12.dp))
    OutlinedTextField(
        value = url,
        onValueChange = onUrlChange,
        label = { Text("RSS feed URL") },
        placeholder = { Text("https://example.com/feed.xml") },
        singleLine = true,
        isError = showUrlError,
        supportingText = if (showUrlError) {
            {
                Text(
                    if (url.trim().startsWith("http://", ignoreCase = true)) {
                        "Use an https:// link. Plain http feeds aren\u2019t supported."
                    } else {
                        "This link can’t be used. Enter a public https:// feed address."
                    }
                )
            }
        } else null,
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged {
                // hasFocus (not isFocused): the focus target lives inside the text field, below this modifier.
                if (urlHadFocus && !it.hasFocus) onUrlFocusLost()
                urlHadFocus = it.hasFocus
            },
        shape = RoundedCornerShape(14.dp),
        colors = fieldColors,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next)
    )
    Spacer(modifier = Modifier.height(12.dp))
    OutlinedTextField(
        value = category,
        onValueChange = { if (it.length <= 24) onCategoryChange(it) },
        label = { Text("Tab label") },
        placeholder = { Text("e.g. Tech, Finance") },
        supportingText = { Text("Shown as a tab on Home (up to 24 characters)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = fieldColors,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done)
    )
}
