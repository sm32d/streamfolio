package uk.sume.streamfolio.ui.components

import uk.sume.streamfolio.ui.theme.cornerShape

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uk.sume.streamfolio.ui.viewmodel.NewsViewModel
import uk.sume.streamfolio.util.OpmlFeed
import uk.sume.streamfolio.util.UrlSecurityValidator

/**
 * The one OPML import sheet (Onboarding and Settings > Backup & Restore).
 * Drops feeds that are unsafe or already imported; if none remain it toasts and calls [onDismiss].
 * Lets the user untick OPML folders and rename the StreamFolio tab each folder maps to, then imports.
 * [onImported] runs after the import has been handed to the view model and the sheet is dismissed.
 */
@Composable
fun ImportFeedsSheet(
    parsedFeeds: List<OpmlFeed>,
    viewModel: NewsViewModel,
    onDismiss: () -> Unit,
    onImported: () -> Unit
) {
    val context = LocalContext.current
    val customFeeds by viewModel.customFeeds.collectAsState()
    val feeds = remember(parsedFeeds, customFeeds) {
        val existingUrls = customFeeds.map { it.url.trim().lowercase() }.toSet()
        parsedFeeds.mapNotNull { opmlFeed ->
            UrlSecurityValidator.sanitizeUrl(opmlFeed.xmlUrl, requireHttps = true)?.let { safeUrl ->
                if (existingUrls.contains(safeUrl.lowercase())) null else opmlFeed.copy(xmlUrl = safeUrl)
            }
        }
    }

    if (feeds.isEmpty()) {
        LaunchedEffect(Unit) {
            Toast.makeText(context, "All feeds in this OPML are already imported!", Toast.LENGTH_LONG).show()
            onDismiss()
        }
        return
    }

    val uniqueCategories = remember(feeds) { feeds.map { it.category }.distinct() }
    val categoryMapping = remember(feeds) {
        mutableStateMapOf<String, String>().apply {
            uniqueCategories.forEach { put(it, it) }
        }
    }
    val selectedCategories = remember(feeds) {
        mutableStateOf(uniqueCategories.toSet())
    }

    AppBottomSheet(
        onDismissRequest = onDismiss,
        title = "Import Feeds (${feeds.size} found)",
        subtitle = "Map OPML folders to StreamFolio tabs, or uncheck categories you don't want to import."
    ) { _ ->
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                uniqueCategories.forEach { originalCategory ->
                    val mappedVal = categoryMapping[originalCategory] ?: originalCategory
                    val isChecked = selectedCategories.value.contains(originalCategory)
                    val categoryFeeds = remember(feeds) { feeds.filter { it.category == originalCategory } }
                    val feedCount = categoryFeeds.size
                    
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                        ),
                        shape = cornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = { checked ->
                                            if (checked) {
                                                selectedCategories.value = selectedCategories.value + originalCategory
                                            } else {
                                                selectedCategories.value = selectedCategories.value - originalCategory
                                            }
                                        },
                                        colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = originalCategory,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Text(
                                    text = "$feedCount feed${if (feedCount > 1) "s" else ""}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            
                            if (isChecked) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Column(
                                    modifier = Modifier.padding(start = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Feeds to import:",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                    )
                                    categoryFeeds.forEach { f ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(5.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.primary)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = f.title,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = mappedVal,
                                    onValueChange = { newVal ->
                                        categoryMapping[originalCategory] = newVal
                                    },
                                    label = { Text("StreamFolio Category Tab Name") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = cornerShape(10.dp),
                                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = MaterialTheme.colorScheme.primary)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    shape = cornerShape(12.dp)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        viewModel.importCustomRssFeeds(
                            feeds = feeds,
                            categoryMapping = categoryMapping.toMap(),
                            selectedCategories = selectedCategories.value
                        )
                        onDismiss()
                        onImported()
                    },
                    enabled = selectedCategories.value.isNotEmpty(),
                    modifier = Modifier.weight(1.5f),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                    shape = cornerShape(12.dp)
                ) {
                    Text("Import Selected", fontWeight = FontWeight.Bold)
                }
            }
    }
}
