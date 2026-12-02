package uk.sume.streamfolio.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Swipe
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import uk.sume.streamfolio.ui.components.InfoNote
import uk.sume.streamfolio.ui.components.SectionLabel
import uk.sume.streamfolio.ui.components.SettingsSelectorField
import uk.sume.streamfolio.ui.components.SubPageTopBar
import uk.sume.streamfolio.ui.theme.getThemeBackgroundBrush
import uk.sume.streamfolio.ui.viewmodel.NewsViewModel

@Composable
fun SettingsGesturesScreen(navController: NavController, viewModel: NewsViewModel) {
    val swipeLeftAction by viewModel.swipeLeftAction.collectAsState()
    val swipeRightAction by viewModel.swipeRightAction.collectAsState()
    val haptic = LocalHapticFeedback.current

    val options = mapOf(
        "bookmark" to ("Toggle Bookmark" to Icons.Outlined.BookmarkAdd),
        "share" to ("Share Article" to Icons.Outlined.Share),
        "read" to ("Toggle Read Status" to Icons.Outlined.CheckCircle),
        "none" to ("None / Disable" to Icons.Outlined.Block)
    )

    val bgBrush = getThemeBackgroundBrush()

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
            SubPageTopBar(title = "Swipe Gestures", onBack = { navController.popBackStack() })

            Spacer(modifier = Modifier.height(20.dp))


            // ⚙️ Section 1: Gesture Action Selectors
            SectionLabel("GESTURE CONFIGURATION")
            Spacer(modifier = Modifier.height(10.dp))

            SettingsSelectorField(
                label = "Swipe left to",
                icon = Icons.Default.KeyboardArrowLeft,
                value = options[swipeLeftAction]?.first ?: "Toggle Bookmark",
                options = options,
                onSelected = {
                    viewModel.setSwipeLeftAction(it)
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }
            )

            Spacer(modifier = Modifier.height(16.dp))

            SettingsSelectorField(
                label = "Swipe right to",
                icon = Icons.Default.KeyboardArrowRight,
                value = options[swipeRightAction]?.first ?: "Share",
                options = options,
                onSelected = {
                    viewModel.setSwipeRightAction(it)
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }
            )

            Spacer(modifier = Modifier.height(28.dp))
            InfoNote("Swipe a story card in the feed to run the action you pick. You feel a short vibration when it triggers.")
        }
    }
}
