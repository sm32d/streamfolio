package uk.sume.streamfolio.ui.components

import uk.sume.streamfolio.ui.theme.cornerShape

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.FolderSpecial
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uk.sume.streamfolio.data.model.Article
import uk.sume.streamfolio.data.model.BookmarkList
import uk.sume.streamfolio.ui.viewmodel.NewsViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaveToListBottomSheet(
    article: Article,
    viewModel: NewsViewModel,
    onDismiss: () -> Unit
) {
    val allLists by viewModel.allBookmarkLists.collectAsState()
    val assignedListIdsFlow by remember(article.link) {
        derivedStateOf { viewModel.getListIdsForArticle(article.link) }
    }
    val assignedListIds by assignedListIdsFlow.collectAsState(initial = emptyList())

    val selectedListIds = remember { mutableStateListOf<Long>() }
    var isInitialized by remember { mutableStateOf(false) }

    LaunchedEffect(assignedListIds, allLists) {
        if (!isInitialized && assignedListIds.isNotEmpty()) {
            selectedListIds.clear()
            selectedListIds.addAll(assignedListIds)
            isInitialized = true
        } else if (!isInitialized && allLists.isNotEmpty()) {
            selectedListIds.clear()
            val lastSavedId = viewModel.prefs.lastSelectedBookmarkListId
            val defaultId = allLists.firstOrNull { it.isDefault }?.id ?: 1L
            val targetInitialId = if (lastSavedId != -1L && allLists.any { it.id == lastSavedId }) {
                lastSavedId
            } else {
                defaultId
            }
            selectedListIds.add(targetInitialId)
            isInitialized = true
        }
    }

    var showCreateField by remember { mutableStateOf(false) }
    var newListName by remember { mutableStateOf("") }

    val wasSaved = article.isBookmarked || assignedListIds.isNotEmpty()
    val trimmedName = newListName.trim()
    val nameTaken = trimmedName.isNotEmpty() && allLists.any { it.name.trim().equals(trimmedName, ignoreCase = true) }
    val pendingName = showCreateField && trimmedName.isNotEmpty() && !nameTaken
    // Unchecking every collection on an already-saved article removes it from Saved; say so on the button.
    val willRemove = wasSaved && selectedListIds.isEmpty() && !pendingName

    fun addPendingList() {
        if (!pendingName) return
        viewModel.createBookmarkList(trimmedName) { newId ->
            if (!selectedListIds.contains(newId)) selectedListIds.add(newId)
        }
        newListName = ""
        showCreateField = false
    }

    AppBottomSheet(
        onDismissRequest = onDismiss,
        title = if (wasSaved) "Manage Collections" else "Save to Collection",
        icon = Icons.Outlined.FolderSpecial
    ) { dismiss ->

        if (allLists.isEmpty()) {
            Text(
                text = "No collections yet. Create one below to save this article.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }

        // Scrollable List of Collections
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 280.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(items = allLists, key = { it.id }) { list ->
                val isChecked = selectedListIds.contains(list.id)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cornerShape(14.dp))
                        .clickable {
                            if (isChecked) {
                                selectedListIds.remove(list.id)
                            } else {
                                selectedListIds.add(list.id)
                            }
                        },
                    color = if (isChecked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                    shape = cornerShape(14.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (list.isDefault) Icons.Outlined.FolderSpecial else Icons.Default.Folder,
                                contentDescription = null,
                                tint = if (isChecked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = list.name,
                                fontSize = 15.sp,
                                fontWeight = if (isChecked) FontWeight.Bold else FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Checkbox(
                            checked = isChecked,
                            onCheckedChange = { checked ->
                                if (checked) {
                                    selectedListIds.add(list.id)
                                } else {
                                    selectedListIds.remove(list.id)
                                }
                            }
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Create Inline Collection
        if (showCreateField) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                OutlinedTextField(
                    value = newListName,
                    onValueChange = { if (it.length <= MAX_COLLECTION_NAME) newListName = it },
                    label = { Text("Collection name") },
                    singleLine = true,
                    isError = nameTaken,
                    supportingText = if (nameTaken) {
                        { Text("You already have a collection with this name") }
                    } else if (newListName.length >= MAX_COLLECTION_NAME - 10) {
                        { Text("${newListName.length}/$MAX_COLLECTION_NAME") }
                    } else null,
                    modifier = Modifier.weight(1f),
                    shape = cornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { addPendingList() })
                )
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { addPendingList() },
                    enabled = pendingName,
                    modifier = Modifier.padding(top = 8.dp),
                    shape = cornerShape(12.dp)
                ) {
                    Text("Add")
                }
            }
        } else {
            TextButton(
                onClick = { showCreateField = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Create New Collection",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Primary action: commits checkbox changes and any collection name still sitting in the field.
        Button(
            onClick = {
                val ids = selectedListIds.toSet()
                val newName = if (pendingName) trimmedName else null
                dismiss {
                    if (newName != null) {
                        viewModel.createBookmarkList(newName) { newId ->
                            viewModel.saveArticleToLists(article, ids + newId)
                        }
                    } else {
                        viewModel.saveArticleToLists(article, ids)
                    }
                }
            },
            enabled = wasSaved || selectedListIds.isNotEmpty() || pendingName,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = cornerShape(25.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (willRemove) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
            )
        ) {
            Text(
                text = when {
                    willRemove -> "Remove from Saved"
                    wasSaved -> "Done"
                    else -> "Save"
                },
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private const val MAX_COLLECTION_NAME = 40
