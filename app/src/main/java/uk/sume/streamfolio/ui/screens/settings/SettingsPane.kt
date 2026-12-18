package uk.sume.streamfolio.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import uk.sume.streamfolio.ui.components.LocalShowSubPageBack
import uk.sume.streamfolio.ui.viewmodel.NewsViewModel

private val nestedRoutes = setOf("settings_reorder", "settings_providers")

/**
 * Decides the back arrow per screen, not for the whole pane, so a screen that is animating out keeps
 * the arrow state it had (otherwise the parent flashes an arrow while Reorder slides in).
 */
@Composable
private fun PaneRoute(route: String, selectedRoute: String, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalShowSubPageBack provides (route in nestedRoutes && route != selectedRoute),
        content = content
    )
}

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
            run {
                NavHost(
                    navController = paneNav,
                    startDestination = remember { selectedRoute },
                    modifier = Modifier
                        .fillMaxHeight()
                        .widthIn(max = 720.dp)
                        .clipToBounds(),
                    // Picking another screen in the list cross-fades; opening or leaving a nested
                    // screen (Manage Content to Reorder / Providers) slides like the single-pane app.
                    enterTransition = {
                        if (targetState.destination.route in nestedRoutes) {
                            slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Left, tween(300, easing = FastOutSlowInEasing))
                        } else fadeIn(tween(200))
                    },
                    exitTransition = {
                        if (targetState.destination.route in nestedRoutes) {
                            slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Left, tween(300, easing = FastOutSlowInEasing))
                        } else fadeOut(tween(150))
                    },
                    popEnterTransition = {
                        if (initialState.destination.route in nestedRoutes) {
                            slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Right, tween(300, easing = FastOutSlowInEasing))
                        } else fadeIn(tween(200))
                    },
                    popExitTransition = {
                        if (initialState.destination.route in nestedRoutes) {
                            slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Right, tween(300, easing = FastOutSlowInEasing))
                        } else fadeOut(tween(150))
                    }
                ) {
                    composable("settings_preferences") { PaneRoute("settings_preferences", selectedRoute) { SettingsPreferencesScreen(paneNav, viewModel) } }
                    composable("settings_gestures") { PaneRoute("settings_gestures", selectedRoute) { SettingsGesturesScreen(paneNav, viewModel) } }
                    composable("settings_categories") { PaneRoute("settings_categories", selectedRoute) { SettingsManageContentScreen(paneNav, viewModel) } }
                    composable("settings_reorder") { PaneRoute("settings_reorder", selectedRoute) { SettingsReorderScreen(paneNav, viewModel) } }
                    composable("settings_providers") { PaneRoute("settings_providers", selectedRoute) { SettingsProvidersScreen(paneNav, viewModel) } }
                    composable("settings_feeds") { PaneRoute("settings_feeds", selectedRoute) { SettingsFeedsScreen(paneNav, viewModel) } }
                    composable("settings_backup") { PaneRoute("settings_backup", selectedRoute) { SettingsBackupScreen(paneNav, viewModel) } }
                    composable("settings_ai") { PaneRoute("settings_ai", selectedRoute) { SettingsAiScreen(paneNav, viewModel) } }
                    composable("settings_licences") { PaneRoute("settings_licences", selectedRoute) { SettingsLicencesScreen(paneNav, viewModel) } }
                }
            }
        }
    }
}
