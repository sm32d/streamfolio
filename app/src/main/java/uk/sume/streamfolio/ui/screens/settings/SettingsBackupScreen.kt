package uk.sume.streamfolio.ui.screens.settings

import uk.sume.streamfolio.util.MAX_BACKUP_BYTES
import uk.sume.streamfolio.util.limitedTo
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import uk.sume.streamfolio.data.model.CustomFeed
import uk.sume.streamfolio.ui.components.CardDivider
import uk.sume.streamfolio.ui.components.ImportFeedsSheet
import uk.sume.streamfolio.ui.components.ConfirmationModalSheet
import uk.sume.streamfolio.ui.components.InfoNote
import uk.sume.streamfolio.ui.components.SectionLabel
import uk.sume.streamfolio.ui.components.SettingsCard
import uk.sume.streamfolio.ui.components.SettingsRow
import uk.sume.streamfolio.ui.components.SubPageTopBar
import uk.sume.streamfolio.ui.theme.getThemeBackgroundBrush
import uk.sume.streamfolio.ui.viewmodel.NewsViewModel
import uk.sume.streamfolio.util.OpmlFeed
import uk.sume.streamfolio.util.OpmlHelper
import uk.sume.streamfolio.util.UrlSecurityValidator
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsBackupScreen(navController: NavController, viewModel: NewsViewModel) {
    val customFeeds by viewModel.customFeeds.collectAsState()
    val context = LocalContext.current
    val bgBrush = getThemeBackgroundBrush()
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    var parsedFeedsToImport by remember { mutableStateOf<List<OpmlFeed>?>(null) }
    var fullBackupJsonToRestore by remember { mutableStateOf<String?>(null) }

    val opmlPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.openInputStream(uri)?.use { inputStream ->
                    val parsed = OpmlHelper.parseOpml(inputStream)
                    if (parsed.isNotEmpty()) {
                        parsedFeedsToImport = parsed
                    } else {
                        viewModel.showInfoToast("No RSS feeds found in this OPML file.", Icons.Default.Info)
                    }
                }
            } catch (e: Exception) {
                viewModel.showInfoToast("Failed to parse OPML: ${e.localizedMessage}", Icons.Default.Error)
            }
        }
    }

    val backupPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.openInputStream(uri)?.use { inputStream ->
                    val jsonText = inputStream.limitedTo(MAX_BACKUP_BYTES).bufferedReader().use { it.readText() }
                    if (jsonText.contains("custom_feeds") && jsonText.contains("preferences")) {
                        fullBackupJsonToRestore = jsonText
                    } else {
                        scope.launch {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            kotlinx.coroutines.delay(200)
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        viewModel.showInfoToast("Invalid backup file.", Icons.Default.Error)
                    }
                }
            } catch (e: Exception) {
                scope.launch {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    kotlinx.coroutines.delay(200)
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }
                viewModel.showInfoToast("Failed to read backup: ${e.localizedMessage}", Icons.Default.Error)
            }
        }
    }

    fun exportSubscriptions(feeds: List<CustomFeed>) {
        if (feeds.isEmpty()) {
            scope.launch {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                kotlinx.coroutines.delay(200)
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            Toast.makeText(context, "You have no custom feeds to export.", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val xmlContent = OpmlHelper.exportFeedsToOpml(feeds)
            val tempFile = File(context.cacheDir, "streamfolio_subscriptions.opml")
            tempFile.writeText(xmlContent)
            
            val authority = "${context.packageName}.fileprovider"
            val uri = FileProvider.getUriForFile(context, authority, tempFile)
            
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/xml"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            context.startActivity(Intent.createChooser(shareIntent, "Export OPML Subscriptions"))
        } catch (e: Exception) {
            scope.launch {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                kotlinx.coroutines.delay(200)
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            Toast.makeText(context, "Failed to export OPML: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
        }
    }

    fun exportFullBackup(backupJson: String) {
        try {
            val tempFile = File(context.cacheDir, "streamfolio_backup.json")
            tempFile.writeText(backupJson)
            
            val authority = "${context.packageName}.fileprovider"
            val uri = FileProvider.getUriForFile(context, authority, tempFile)
            
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            context.startActivity(Intent.createChooser(shareIntent, "Export StreamFolio Backup"))
        } catch (e: Exception) {
            scope.launch {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                kotlinx.coroutines.delay(200)
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            Toast.makeText(context, "Failed to export backup: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
        }
    }

    // OPML Import Confirmation Bottom Sheet
    parsedFeedsToImport?.let { parsed ->
        ImportFeedsSheet(
            parsedFeeds = parsed,
            viewModel = viewModel,
            onDismiss = { parsedFeedsToImport = null },
            onImported = { viewModel.showInfoToast("Feeds imported successfully!", Icons.Default.Check) }
        )
    }

    // Settings Restore Confirmation Dialog
    if (fullBackupJsonToRestore != null) {
        val backupJson = fullBackupJsonToRestore!!
        ConfirmationModalSheet(
            title = "Restore Settings",
            message = "This will overwrite all of your current custom RSS feeds, swipe action choices, categories, and translation preferences. Are you sure you want to proceed?",
            icon = Icons.Default.Warning,
            primaryButtonText = "Restore Settings",
            primaryButtonColor = MaterialTheme.colorScheme.error,
            onPrimaryClick = {
                viewModel.restoreSettingsBackup(
                    backupJson = backupJson,
                    onSuccess = {
                        scope.launch {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            kotlinx.coroutines.delay(100)
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        viewModel.showInfoToast("Backup restored successfully!", Icons.Default.Check)
                    },
                    onError = { e ->
                        scope.launch {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            kotlinx.coroutines.delay(200)
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        viewModel.showInfoToast("Restore failed: ${e.localizedMessage}", Icons.Default.Error)
                    }
                )
                fullBackupJsonToRestore = null
            },
            secondaryButtonText = "Cancel",
            onSecondaryClick = { fullBackupJsonToRestore = null },
            onDismiss = { fullBackupJsonToRestore = null }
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 120.dp)
        ) {
            SubPageTopBar(title = "Backup & Restore", onBack = { navController.popBackStack() })

            Spacer(modifier = Modifier.height(20.dp))


            SectionLabel("FULL SETTINGS BACKUP")
            Spacer(modifier = Modifier.height(10.dp))

            SettingsCard {
                SettingsRow(
                    icon = Icons.Default.SettingsBackupRestore,
                    iconBg = MaterialTheme.colorScheme.primary,
                    title = "Import Settings",
                    subtitle = "Restore app preferences, feeds & gestures from JSON",
                    onClick = { backupPickerLauncher.launch("*/*") }
                )
                CardDivider()
                SettingsRow(
                    icon = Icons.Default.Save,
                    iconBg = MaterialTheme.colorScheme.secondary,
                    title = "Export Settings",
                    subtitle = "Backup preferences & feeds to standard JSON file",
                    onClick = {
                        scope.launch {
                            try {
                                val backupJson = viewModel.generateBackupJson()
                                exportFullBackup(backupJson)
                            } catch (e: Exception) {
                                Toast.makeText(context, "Failed to create backup: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                )
            }

            Spacer(modifier = Modifier.height(28.dp))

            SectionLabel("OPML SUBSCRIPTION OUTLINE")
            Spacer(modifier = Modifier.height(10.dp))

            SettingsCard {
                SettingsRow(
                    icon = Icons.Default.CloudUpload,
                    iconBg = MaterialTheme.colorScheme.tertiary,
                    title = "Import OPML",
                    subtitle = "Upload RSS subscription list outline file",
                    onClick = { opmlPickerLauncher.launch("*/*") }
                )
                CardDivider()
                SettingsRow(
                    icon = Icons.Default.CloudDownload,
                    iconBg = MaterialTheme.colorScheme.primary,
                    title = "Export OPML",
                    subtitle = "Save RSS subscription list outline file",
                    onClick = { exportSubscriptions(customFeeds) }
                )
            }

            Spacer(modifier = Modifier.height(28.dp))
            InfoNote("Full Settings Backups generate a standard text JSON file that securely restores feeds, category orders, UI gestures, and translation choices.")
        }
    }
}
