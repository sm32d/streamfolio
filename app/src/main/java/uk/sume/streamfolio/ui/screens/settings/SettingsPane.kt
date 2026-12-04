package uk.sume.streamfolio.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import uk.sume.streamfolio.ui.components.LocalShowSubPageBack
import uk.sume.streamfolio.ui.viewmodel.NewsViewModel

private val nestedRoutes = setOf("settings_reorder", "settings_providers")

/**
 * The right-hand pane of the two-pane Settings layout (wide windows): the screen picked in the list
 * beside it. It has its own NavController so a screen can still open its own sub-screens (Manage
 * Content to Reorder tabs / Default providers) and go back, without touching the app's back stack.
 * The top-level screen hides its back arrow; the list is the way back.
 */
@Composable
fun SettingsPane(
    viewModel: NewsViewModel,
    modifier: Modifier = Modifier
) {
    val selectedRoute by viewModel.splitSettingsRoute.collectAsState()
    val paneNav = rememberNavController()
    val backEntry by paneNav.currentBackStackEntryAsState()
    // Nested = a screen opened from inside the selected one (Manage Content -> Reorder / Providers).
    // Derived from the route rather than the back stack so it is plain composition state.
    val currentRoute = backEntry?.destination?.route
    val isNested = currentRoute != null && currentRoute != selectedRoute &&
        currentRoute in nestedRoutes

    // The list picked a different screen: replace whatever the pane was showing.
    LaunchedEffect(selectedRoute) {
        if (paneNav.currentDestination?.route != selectedRoute) {
            paneNav.navigate(selectedRoute) {
                popUpTo(paneNav.graph.id) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    // System Back steps out of a nested screen first.
    BackHandler(enabled = isNested) { paneNav.popBackStack() }

    Box(modifier = modifier) {
        // Hairline between the list and the screen.
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .width(1.dp)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 1.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            CompositionLocalProvider(LocalShowSubPageBack provides isNested) {
                NavHost(
                    navController = paneNav,
                    startDestination = remember { selectedRoute },
                    modifier = Modifier
                        .fillMaxHeight()
                        .widthIn(max = 720.dp),
                    enterTransition = { fadeIn(tween(200)) },
                    exitTransition = { fadeOut(tween(150)) },
                    popEnterTransition = { fadeIn(tween(200)) },
                    popExitTransition = { fadeOut(tween(150)) }
                ) {
                    composable("settings_preferences") { SettingsPreferencesScreen(paneNav, viewModel) }
                    composable("settings_gestures") { SettingsGesturesScreen(paneNav, viewModel) }
                    composable("settings_categories") { SettingsManageContentScreen(paneNav, viewModel) }
                    composable("settings_reorder") { SettingsReorderScreen(paneNav, viewModel) }
                    composable("settings_providers") { SettingsProvidersScreen(paneNav, viewModel) }
                    composable("settings_feeds") { SettingsFeedsScreen(paneNav, viewModel) }
                    composable("settings_backup") { SettingsBackupScreen(paneNav, viewModel) }
                    composable("settings_ai") { SettingsAiScreen(paneNav, viewModel) }
                }
            }
        }
    }
}
