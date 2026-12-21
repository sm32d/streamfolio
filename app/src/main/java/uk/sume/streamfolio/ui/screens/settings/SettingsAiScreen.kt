package uk.sume.streamfolio.ui.screens.settings

import uk.sume.streamfolio.ui.theme.cornerShape

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import uk.sume.streamfolio.ui.components.AppDropdownMenu
import uk.sume.streamfolio.ui.components.CardDivider
import uk.sume.streamfolio.ui.components.HapticSwitch
import uk.sume.streamfolio.ui.components.SettingsCard
import uk.sume.streamfolio.ui.components.SubPageTopBar
import uk.sume.streamfolio.ui.theme.getThemeBackgroundBrush
import uk.sume.streamfolio.ui.viewmodel.LanguagePackState
import uk.sume.streamfolio.ui.viewmodel.NewsViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsAiScreen(navController: NavController, viewModel: NewsViewModel) {
    val isAiEnabled by viewModel.isAiEnabled.collectAsState()
    val isTranslationEnabled by viewModel.isTranslationEnabled.collectAsState()
    val isSummaryEnabled by viewModel.isSummaryEnabled.collectAsState()
    val isSmartTagsEnabled by viewModel.isSmartTagsEnabled.collectAsState()
    val isGeminiSupported by viewModel.isGeminiSupported.collectAsState()
    val packState by viewModel.languagePackState.collectAsState()

    val targetLang by viewModel.translationTargetLanguage.collectAsState()
    var showLangDropdown by remember { mutableStateOf(false) }

    val languagesMap = mapOf(
        "en" to "English",
        "es" to "Español",
        "fr" to "Français",
        "de" to "Deutsch",
        "hi" to "हिन्दी",
        "zh" to "中文"
    )
    val targetLangName = languagesMap[targetLang] ?: "English"

    val bgBrush = getThemeBackgroundBrush()
    val isGeminiAvail = isGeminiSupported != false

    // Learn whether the language pack is already here (or waiting for Wi-Fi) when the page opens.
    LaunchedEffect(isAiEnabled, isTranslationEnabled, targetLang) {
        if (isAiEnabled && isTranslationEnabled && packState is LanguagePackState.Unknown) {
            viewModel.triggerBackgroundAiPreDownload()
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
        ) {
            SubPageTopBar(title = "AI Services", onBack = { navController.popBackStack() })

            Spacer(modifier = Modifier.height(20.dp))

            // Master switch
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cornerShape(24.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            )
                        )
                    )
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                        cornerShape(24.dp)
                    )
                    .toggleable(
                        value = isAiEnabled,
                        role = Role.Switch,
                        onValueChange = { viewModel.setAiEnabled(it) }
                    )
                    .padding(20.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            FeatureChip(
                                icon = Icons.Default.AutoAwesome,
                                color = MaterialTheme.colorScheme.primary,
                                enabled = true,
                                size = 46.dp
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = "On-device AI",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                                    modifier = Modifier.padding(top = 4.dp)
                                ) {
                                    Text(
                                        text = "Nothing leaves your phone",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        HapticSwitch(
                            checked = isAiEnabled,
                            onCheckedChange = { viewModel.setAiEnabled(it) },
                            modifier = Modifier.clearAndSetSemantics { }
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = "Translation, key insights and tags run on this phone. Your reading activity is never sent to a cloud service.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                        lineHeight = 18.sp
                    )
                }
            }

            if (!isAiEnabled) {
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Turn on On-device AI to use the features below.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (isAiEnabled) 1f else 0.5f)
            ) {
                Spacer(modifier = Modifier.height(28.dp))

                // TRANSLATION
                SectionLabel("TRANSLATION")
                Spacer(modifier = Modifier.height(10.dp))

                SettingsCard {
                    AiToggleRow(
                        icon = Icons.Default.Translate,
                        chipColor = MaterialTheme.colorScheme.primary,
                        title = "Offline Translation",
                        subtitle = "Translate foreign-language articles on this phone",
                        checked = isTranslationEnabled,
                        enabled = isAiEnabled,
                        onCheckedChange = { viewModel.setTranslationEnabled(it) }
                    )

                    if (isTranslationEnabled) {
                        Column(modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 16.dp)) {
                            Box {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(cornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                        .clickable(
                                            enabled = isAiEnabled,
                                            role = Role.Button,
                                            onClickLabel = "Choose target language"
                                        ) { showLangDropdown = true }
                                        .semantics { stateDescription = targetLangName }
                                        .padding(horizontal = 14.dp, vertical = 14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Target Language",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = targetLangName,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Icon(
                                            imageVector = Icons.Default.ArrowDropDown,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                        )
                                    }
                                }

                                AppDropdownMenu(
                                    expanded = showLangDropdown,
                                    onDismissRequest = { showLangDropdown = false }
                                ) {
                                    languagesMap.forEach { (code, label) ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    label,
                                                    fontWeight = if (code == targetLang) FontWeight.Bold else FontWeight.Normal
                                                )
                                            },
                                            trailingIcon = {
                                                if (code == targetLang) {
                                                    Icon(
                                                        imageVector = Icons.Default.Check,
                                                        contentDescription = "Selected",
                                                        tint = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                            },
                                            onClick = {
                                                showLangDropdown = false
                                                if (code != targetLang) {
                                                    viewModel.setTranslationTargetLanguage(code)
                                                    viewModel.triggerBackgroundAiPreDownload()
                                                }
                                            }
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            LanguagePackStatus(
                                state = packState,
                                langName = targetLangName,
                                onDownload = { viewModel.triggerBackgroundAiPreDownload(userConfirmed = true) }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(28.dp))

                // SUMMARIES & TAGS
                SectionLabel("SUMMARIES & TAGS")
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = when (isGeminiSupported) {
                        true -> "Gemini Nano is available on this device."
                        false -> "Gemini Nano isn't available on this device, so key insights are off and tags use keywords."
                        else -> "Checking whether this device supports Gemini Nano…"
                    },
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
                Spacer(modifier = Modifier.height(10.dp))

                SettingsCard {
                    AiToggleRow(
                        icon = Icons.Default.AutoAwesome,
                        chipColor = MaterialTheme.colorScheme.secondary,
                        title = "AI Key Insights",
                        subtitle = if (isGeminiAvail) "Summarise an article in a few bullet points" else "Needs Gemini Nano",
                        checked = isSummaryEnabled && isGeminiAvail,
                        enabled = isAiEnabled && isGeminiAvail,
                        onCheckedChange = { viewModel.setSummaryEnabled(it) }
                    )

                    CardDivider()

                    AiToggleRow(
                        icon = Icons.Default.Category,
                        chipColor = MaterialTheme.colorScheme.tertiary,
                        title = "Smart Tags",
                        subtitle = if (isGeminiAvail) "Topic tags on articles" else "Keyword tags (no Gemini Nano)",
                        checked = isSmartTagsEnabled,
                        enabled = isAiEnabled,
                        onCheckedChange = { viewModel.setSmartTagsEnabled(it) },
                        badge = "BETA"
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.sp,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
    )
}

/** Solid tonal chip, same treatment as the Settings list icons. */
@Composable
private fun FeatureChip(
    icon: ImageVector,
    color: androidx.compose.ui.graphics.Color,
    enabled: Boolean,
    size: androidx.compose.ui.unit.Dp = 40.dp
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(if (enabled) color else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            modifier = Modifier.size(size * 0.5f)
        )
    }
}

/** A whole row is the switch's hit target, announced as one switch with its title and subtitle. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiToggleRow(
    icon: ImageVector,
    chipColor: androidx.compose.ui.graphics.Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    badge: String? = null
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onCheckedChange(it)
                }
            )
            .padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            FeatureChip(icon = icon, color = chipColor, enabled = enabled)
            Spacer(modifier = Modifier.width(14.dp))
            Column {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.Center,
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                    if (badge != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.15f)
                        ) {
                            Text(
                                text = badge,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                softWrap = false,
                                color = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        HapticSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            modifier = Modifier.clearAndSetSemantics { }
        )
    }
}

/** Says where the offline language pack stands, and offers the one action that fits. */
@Composable
private fun LanguagePackStatus(
    state: LanguagePackState,
    langName: String,
    onDownload: () -> Unit
) {
    val message = when (state) {
        is LanguagePackState.Unknown -> "Language packs are about 30 MB each. They download once; after that translation works offline."
        is LanguagePackState.WaitingForWifi -> "You're on mobile data, so the ~30 MB $langName pack hasn't downloaded. It downloads on Wi-Fi, or you can start it now."
        is LanguagePackState.Downloading -> "Downloading the $langName pack (~30 MB)…"
        is LanguagePackState.Ready -> "The $langName pack is on this device. Translation works offline."
        is LanguagePackState.Failed -> "Couldn't download the $langName pack. Check your connection and try again."
    }
    val actionLabel = when (state) {
        is LanguagePackState.WaitingForWifi -> "Download now"
        is LanguagePackState.Failed -> "Retry"
        else -> null
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = cornerShape(12.dp),
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Box(modifier = Modifier.size(16.dp).padding(top = 1.dp), contentAlignment = Alignment.Center) {
                    when (state) {
                        is LanguagePackState.Downloading -> CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        is LanguagePackState.Ready -> Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        else -> Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = message,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
            if (actionLabel != null) {
                TextButton(
                    onClick = onDownload,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(actionLabel, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
