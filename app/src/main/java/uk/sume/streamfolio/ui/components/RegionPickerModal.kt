package uk.sume.streamfolio.ui.components

import uk.sume.streamfolio.ui.theme.cornerShape

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RegionPickerModal(
    selectedRegionCode: String,
    onRegionSelected: (String) -> Unit,
    onDismissRequest: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }

    val filteredRegions = remember(searchQuery) {
        if (searchQuery.isBlank()) {
            RegionUtils.ALL_REGIONS
        } else {
            val query = searchQuery.trim().lowercase()
            RegionUtils.ALL_REGIONS.filter {
                it.name.lowercase().contains(query) ||
                it.code.lowercase().contains(query)
            }
        }
    }

    // Group filtered regions by their first character
    val groupedRegions = remember(filteredRegions) {
        filteredRegions.groupBy { it.name.first().uppercaseChar() }
    }

    val availableLetters = remember(groupedRegions) {
        groupedRegions.keys.sorted()
    }

    val listState = rememberLazyListState()

    // Map letter to target item index in LazyColumn
    val letterIndexMap = remember(groupedRegions) {
        val map = mutableMapOf<Char, Int>()
        var currentIndex = 0
        groupedRegions.forEach { (letter, regions) ->
            map[letter] = currentIndex
            // +1 for header item, plus number of region items in this group
            currentIndex += 1 + regions.size
        }
        map
    }

    // Open with the current region in view.
    LaunchedEffect(Unit) {
        val group = groupedRegions.entries.firstOrNull { (_, list) -> list.any { it.code.equals(selectedRegionCode, ignoreCase = true) } }
        if (group != null) {
            val within = group.value.indexOfFirst { it.code.equals(selectedRegionCode, ignoreCase = true) }
            val target = (letterIndexMap[group.key] ?: 0) + 1 + within
            listState.scrollToItem((target - 2).coerceAtLeast(0))
        }
    }

    AppBottomSheet(
        onDismissRequest = onDismissRequest,
        title = "Select Region",
        icon = Icons.Default.Public,
        padContent = false
    ) { _ ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.78f)
        ) {

            // Search Field
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                placeholder = {
                    Text(
                        "Search country...",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Search",
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear search",
                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                            )
                        }
                    }
                },
                singleLine = true,
                shape = cornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)
                )
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Main List + Right Side Alphabet Index Rail
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                // Region List
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 24.dp, end = 8.dp)
                ) {
                    groupedRegions.forEach { (letter, regionsInGroup) ->
                        // Header
                        item(key = "header_$letter") {
                            Text(
                                text = letter.toString(),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surface)
                                    .padding(vertical = 6.dp, horizontal = 12.dp)
                            )
                        }

                        // Items
                        itemsIndexed(
                            items = regionsInGroup,
                            key = { _, item -> item.code }
                        ) { _, region ->
                            val isSelected = region.code.equals(selectedRegionCode, ignoreCase = true)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .clip(cornerShape(14.dp))
                                    .background(
                                        if (isSelected)
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                        else
                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (isSelected)
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                                        else
                                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f),
                                        shape = cornerShape(14.dp)
                                    )
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onRegionSelected(region.code)
                                        onDismissRequest()
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    RegionFlagBadge(code = region.code)
                                    Spacer(modifier = Modifier.width(14.dp))
                                    Text(
                                        text = region.name,
                                        fontSize = 15.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                }

                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Selected",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Right-side alphabet index: one 40 dp-wide strip; tap or drag anywhere on it to jump.
                if (availableLetters.size > 1) {
                    var railHeight by remember { mutableIntStateOf(0) }
                    var lastLetter by remember { mutableStateOf<Char?>(null) }
                    fun jumpTo(y: Float) {
                        if (railHeight <= 0) return
                        val i = ((y / railHeight) * availableLetters.size).toInt()
                            .coerceIn(0, availableLetters.size - 1)
                        val letter = availableLetters[i]
                        if (letter != lastLetter) {
                            lastLetter = letter
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            letterIndexMap[letter]?.let { target ->
                                coroutineScope.launch { listState.scrollToItem(target) }
                            }
                        }
                    }
                    Column(
                        modifier = Modifier
                            .width(40.dp)
                            .fillMaxHeight()
                            .onSizeChanged { railHeight = it.height }
                            .semantics { contentDescription = "Alphabet index. Tap or drag to jump to a letter." }
                            .pointerInput(availableLetters) {
                                detectTapGestures(onPress = { offset ->
                                    lastLetter = null
                                    jumpTo(offset.y)
                                })
                            }
                            .pointerInput(availableLetters) {
                                detectVerticalDragGestures(
                                    onDragStart = { offset -> lastLetter = null; jumpTo(offset.y) },
                                    onVerticalDrag = { change, _ -> jumpTo(change.position.y) }
                                )
                            },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        availableLetters.forEach { letter ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = letter.toString(),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }            }
        }
    }
}
