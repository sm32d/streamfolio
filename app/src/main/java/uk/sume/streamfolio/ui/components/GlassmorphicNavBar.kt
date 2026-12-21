package uk.sume.streamfolio.ui.components

import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import uk.sume.streamfolio.ui.theme.LocalBroadsheet
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

enum class BottomTab(val route: String, val icon: ImageVector, val label: String) {
    HOME("home_screen", Icons.Default.Home, "Home"),
    SEARCH("search_screen", Icons.Default.Search, "Search"),
    BOOKMARKS("bookmarks_screen", Icons.Default.Bookmark, "Saved"),
    SETTINGS("settings_screen", Icons.Default.Settings, "Settings")
}

/**
 * Standard Material 3 bottom navigation bar. Opaque tonal surface that handles the system
 * navigation-bar inset itself; screens reserve [BOTTOM_NAV_HEIGHT] so content is never hidden.
 * (File/function name kept from the former floating "glass" bar to limit churn.)
 */
@Composable
fun GlassmorphicNavBar(
    selectedTab: BottomTab,
    onTabSelected: (BottomTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current

    // containerColor set explicitly: the static colour schemes don't define surfaceContainer,
    // which would otherwise fall back to Material's baseline purple tint.
    val broadsheet = LocalBroadsheet.current
    val ruleColor = androidx.compose.material3.MaterialTheme.colorScheme.onBackground
    NavigationBar(
        modifier = if (broadsheet) {
            modifier.drawBehind { drawLine(ruleColor, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 2.dp.toPx()) }
        } else modifier,
        containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surface
    ) {
        BottomTab.values().forEach { tab ->
            NavigationBarItem(
                selected = tab == selectedTab,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onTabSelected(tab)
                },
                icon = { Icon(imageVector = tab.icon, contentDescription = null) },
                label = {
                    // Uppercase tracked labels overflow the item at large font sizes, so only use them up to ~1.15x.
                    val caps = broadsheet && androidx.compose.ui.platform.LocalDensity.current.fontScale <= 1.15f
                    Text(if (caps) tab.label.uppercase() else tab.label, maxLines = 1, softWrap = false)
                },
                colors = if (broadsheet) {
                    androidx.compose.material3.NavigationBarItemDefaults.colors(
                        indicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                        selectedIconColor = androidx.compose.material3.MaterialTheme.colorScheme.primary,
                        selectedTextColor = androidx.compose.material3.MaterialTheme.colorScheme.primary
                    )
                } else androidx.compose.material3.NavigationBarItemDefaults.colors()
            )
        }
    }
}

/**
 * Navigation rail used instead of [GlassmorphicNavBar] when the window is wide (tablets, landscape
 * phones, split-screen on large devices). Same four destinations, same haptics.
 */
@Composable
fun AppNavRail(
    selectedTab: BottomTab,
    onTabSelected: (BottomTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    NavigationRail(
        modifier = modifier,
        containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surface
    ) {
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.weight(1f))
        BottomTab.values().forEach { tab ->
            NavigationRailItem(
                selected = tab == selectedTab,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onTabSelected(tab)
                },
                icon = { Icon(imageVector = tab.icon, contentDescription = null) },
                label = { Text(tab.label) }
            )
        }
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.weight(1f))
    }
}
