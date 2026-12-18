package uk.sume.streamfolio.ui.navigation

import androidx.compose.animation.*
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import uk.sume.streamfolio.ui.components.BottomTab
import uk.sume.streamfolio.ui.components.AppNavRail
import uk.sume.streamfolio.ui.components.GlassmorphicNavBar
import androidx.compose.foundation.background
import androidx.compose.ui.platform.LocalConfiguration
import uk.sume.streamfolio.ui.theme.getThemeBackgroundBrush
import uk.sume.streamfolio.ui.components.TtsMiniPlayer
import uk.sume.streamfolio.ui.components.TtsLyricsVisualizer
import uk.sume.streamfolio.ui.components.BookmarkToastBanner
import uk.sume.streamfolio.ui.screens.*
import uk.sume.streamfolio.ui.screens.settings.*
import uk.sume.streamfolio.ui.viewmodel.NewsViewModel
import java.net.URLDecoder
import java.net.URLEncoder

@Composable
fun AppNavigation(viewModel: NewsViewModel) {
    val navController = rememberNavController()

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    // Two-pane layout: from 840dp wide, Home, Search and Saved show the list beside the article, and
    // Settings shows its list beside the chosen screen.
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val showSplit = screenWidthDp >= SPLIT_PANE_MIN_WIDTH_DP && currentRoute in splitPaneRoutes
    val showSettingsSplit = showSplit && currentRoute == BottomTab.SETTINGS.route
    SideEffect {
        // Article opening is only redirected into the pane on Home, Search and Saved.
        viewModel.isSplitLayoutActive = showSplit && !showSettingsSplit
        viewModel.isSplitSettingsActive = showSettingsSplit
    }

    val pendingUrl by viewModel.pendingArticleUrl.collectAsState()
    LaunchedEffect(pendingUrl) {
        pendingUrl?.let { url ->
            viewModel.setPendingArticleUrl(null)
            if (viewModel.isSplitLayoutActive) {
                viewModel.selectSplitArticle(url)
            } else {
                val encodedUrl = URLEncoder.encode(url, "UTF-8")
                navController.navigate("detail_screen/$encodedUrl")
            }
        }
    }

    val bottomBarRoutes = listOf(
        BottomTab.HOME.route,
        BottomTab.SEARCH.route,
        BottomTab.BOOKMARKS.route,
        BottomTab.SETTINGS.route,
        "bookmark_collection_detail/{listId}"
    )

    val showNavChrome = currentRoute in bottomBarRoutes

    // Wide windows (tablet, landscape phone, large split-screen): navigation rail on the start edge and a
    // capped content column instead of a stretched phone layout.
    val isWide = LocalConfiguration.current.screenWidthDp >= 600
    // Wide windows rebuild a larger Home/Saved tree on a tab switch; that first frame can take ~250 ms and would eat a 300 ms slide, so the slide runs longer there.
    val tabSlideMs = if (isWide) 520 else 300
    val showBottomBar = showNavChrome && !isWide
    val showRail = showNavChrome && isWide

    val startDestination = if (viewModel.prefs.isCompletedOnboarding) {
        BottomTab.HOME.route
    } else {
        "onboarding"
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp)
    ) { innerPadding ->
        Box(
            modifier = Modifier.fillMaxSize().background(getThemeBackgroundBrush())
        ) {
            @OptIn(ExperimentalSharedTransitionApi::class)
            SharedTransitionLayout(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = if (showRail) 80.dp else 0.dp)
                    // Every tab uses the same column width (start-aligned 380 dp list pane in split mode,
                    // a centred capped column otherwise), so the tab slide transitions stay smooth.
                    .then(
                        if (showSplit) {
                            Modifier
                                .wrapContentWidth(Alignment.Start)
                                .width(SPLIT_LIST_PANE_WIDTH_DP.dp)
                                // Slides stay inside the list column instead of sweeping over the
                                // rail and the right pane.
                                .then(Modifier.clipToBounds())
                        } else {
                            Modifier
                                .wrapContentWidth(Alignment.CenterHorizontally)
                                .widthIn(max = if (isWide) 720.dp else Dp.Unspecified)
                        }
                    )
            ) {
                NavHost(
                    navController = navController,
                    startDestination = startDestination,
                    modifier = Modifier.fillMaxSize(),
                    enterTransition = { fadeIn(animationSpec = tween(250)) },
                    exitTransition = { fadeOut(animationSpec = tween(250)) }
                ) {
                composable("onboarding") {
                    OnboardingScreen(navController = navController, viewModel = viewModel)
                }
                composable(
                    route = BottomTab.HOME.route,
                    enterTransition = { tabEnterTransition(tabSlideMs) },
                    exitTransition = { tabExitTransition(tabSlideMs) },
                    // Going to Home pops the other tabs off the back stack, which uses the pop transitions;
                    // without these it fell back to a plain fade while every other tab switch slides.
                    popEnterTransition = { tabEnterTransition(tabSlideMs) },
                    popExitTransition = { tabExitTransition(tabSlideMs) }
                ) {
                    HomeScreen(
                        navController = navController,
                        viewModel = viewModel,
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = this
                    )
                }
                composable(
                    route = BottomTab.SEARCH.route,
                    enterTransition = { tabEnterTransition(tabSlideMs) },
                    exitTransition = { tabExitTransition(tabSlideMs) },
                    // Going to Home pops the other tabs off the back stack, which uses the pop transitions;
                    // without these it fell back to a plain fade while every other tab switch slides.
                    popEnterTransition = { tabEnterTransition(tabSlideMs) },
                    popExitTransition = { tabExitTransition(tabSlideMs) }
                ) {
                    SearchScreen(
                        navController = navController,
                        viewModel = viewModel,
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = this
                    )
                }
                composable(
                    route = BottomTab.BOOKMARKS.route,
                    enterTransition = { tabEnterTransition(tabSlideMs) },
                    exitTransition = { tabExitTransition(tabSlideMs) },
                    // Going to Home pops the other tabs off the back stack, which uses the pop transitions;
                    // without these it fell back to a plain fade while every other tab switch slides.
                    popEnterTransition = { tabEnterTransition(tabSlideMs) },
                    popExitTransition = { tabExitTransition(tabSlideMs) }
                ) {
                    BookmarkScreen(
                        navController = navController,
                        viewModel = viewModel,
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = this
                    )
                }
                composable(
                    route = BottomTab.SETTINGS.route,
                    enterTransition = { tabEnterTransition(tabSlideMs) },
                    exitTransition = { tabExitTransition(tabSlideMs) },
                    // Going to Home pops the other tabs off the back stack, which uses the pop transitions;
                    // without these it fell back to a plain fade while every other tab switch slides.
                    popEnterTransition = { tabEnterTransition(tabSlideMs) },
                    popExitTransition = { tabExitTransition(tabSlideMs) }
                ) {
                    SettingsScreen(navController = navController, viewModel = viewModel)
                }

            composable(
                route = "settings_preferences",
                enterTransition = {
                    slideIntoContainer(
                        AnimatedContentTransitionScope.SlideDirection.Left,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                },
                exitTransition = {
                    slideOutOfContainer(
                        AnimatedContentTransitionScope.SlideDirection.Left,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                },
                popEnterTransition = {
                    slideIntoContainer(
                        AnimatedContentTransitionScope.SlideDirection.Right,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                },
                popExitTransition = {
                    slideOutOfContainer(
                        AnimatedContentTransitionScope.SlideDirection.Right,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                }
            ) {
                SettingsPreferencesScreen(navController = navController, viewModel = viewModel)
            }
            composable(
                route = "settings_ai",
                enterTransition = {
                    slideIntoContainer(
                        AnimatedContentTransitionScope.SlideDirection.Left,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                },
                exitTransition = {
                    slideOutOfContainer(
                        AnimatedContentTransitionScope.SlideDirection.Left,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                },
                popEnterTransition = {
                    slideIntoContainer(
                        AnimatedContentTransitionScope.SlideDirection.Right,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                },
                popExitTransition = {
                    slideOutOfContainer(
                        AnimatedContentTransitionScope.SlideDirection.Right,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                }
            ) {
                SettingsAiScreen(navController = navController, viewModel = viewModel)
            }
            composable(
                route = "settings_categories",
                enterTransition = {
                    slideIntoContainer(
                        AnimatedContentTransitionScope.SlideDirection.Left,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                },
                exitTransition = {
                    slideOutOfContainer(
                        AnimatedContentTransitionScope.SlideDirection.Left,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                },
                popEnterTransition = {
                    slideIntoContainer(
                        AnimatedContentTransitionScope.SlideDirection.Right,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                },
                popExitTransition = {
                    slideOutOfContainer(
                        AnimatedContentTransitionScope.SlideDirection.Right,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                }
            ) {
                SettingsManageContentScreen(navController = navController, viewModel = viewModel)
            }
            composable(
                route = "settings_reorder",
                enterTransition = {
                    slideIntoContainer(
                        AnimatedContentTransitionScope.SlideDirection.Left,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                },
                exitTransition = {
                    slideOutOfContainer(
                        AnimatedContentTransitionScope.SlideDirection.Left,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                },
                popEnterTransition = {
                    slideIntoContainer(
                        AnimatedContentTransitionScope.SlideDirection.Right,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                },
                popExitTransition = {
                    slideOutOfContainer(
                        AnimatedContentTransitionScope.SlideDirection.Right,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                }
            ) {
                SettingsReorderScreen(navController = navController, viewModel = viewModel)
            }
            composable(
                route = "settings_providers",
                enterTransition = {
                    slideIntoContainer(
                        AnimatedContentTransitionScope.SlideDirection.Left,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                },
                exitTransition = {
                    slideOutOfContainer(
                        AnimatedContentTransitionScope.SlideDirection.Left,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                },
                popEnterTransition = {
                    slideIntoContainer(
                        AnimatedContentTransitionScope.SlideDirection.Right,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                },
                popExitTransition = {
                    slideOutOfContainer(
                        AnimatedContentTransitionScope.SlideDirection.Right,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                }
            ) {
                SettingsProvidersScreen(navController = navController, viewModel = viewModel)
            }
            composable(
                route = "settings_feeds",
                enterTransition = {
                    slideIntoContainer(
                        AnimatedContentTransitionScope.SlideDirection.Left,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                },
                exitTransition = {
                    slideOutOfContainer(
                        AnimatedContentTransitionScope.SlideDirection.Left,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                },
                popEnterTransition = {
                    slideIntoContainer(
                        AnimatedContentTransitionScope.SlideDirection.Right,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                },
                popExitTransition = {
                    slideOutOfContainer(
                        AnimatedContentTransitionScope.SlideDirection.Right,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                }
            ) {
                SettingsFeedsScreen(navController = navController, viewModel = viewModel)
            }
            composable(
                route = "settings_backup",
                enterTransition = {
                    slideIntoContainer(
                        AnimatedContentTransitionScope.SlideDirection.Left,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                },
                exitTransition = {
                    slideOutOfContainer(
                        AnimatedContentTransitionScope.SlideDirection.Left,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                },
                popEnterTransition = {
                    slideIntoContainer(
                        AnimatedContentTransitionScope.SlideDirection.Right,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                },
                popExitTransition = {
                    slideOutOfContainer(
                        AnimatedContentTransitionScope.SlideDirection.Right,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                }
            ) {
                SettingsBackupScreen(navController = navController, viewModel = viewModel)
            }
            composable(
                route = "settings_gestures",
                enterTransition = {
                    slideIntoContainer(
                        AnimatedContentTransitionScope.SlideDirection.Left,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                },
                exitTransition = {
                    slideOutOfContainer(
                        AnimatedContentTransitionScope.SlideDirection.Left,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                },
                popEnterTransition = {
                    slideIntoContainer(
                        AnimatedContentTransitionScope.SlideDirection.Right,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                },
                popExitTransition = {
                    slideOutOfContainer(
                        AnimatedContentTransitionScope.SlideDirection.Right,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                }
            ) {
                SettingsGesturesScreen(navController = navController, viewModel = viewModel)
            }
            composable(
                route = "settings_licences",
                enterTransition = {
                    slideIntoContainer(
                        AnimatedContentTransitionScope.SlideDirection.Left,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                },
                exitTransition = {
                    slideOutOfContainer(
                        AnimatedContentTransitionScope.SlideDirection.Left,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                },
                popEnterTransition = {
                    slideIntoContainer(
                        AnimatedContentTransitionScope.SlideDirection.Right,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                },
                popExitTransition = {
                    slideOutOfContainer(
                        AnimatedContentTransitionScope.SlideDirection.Right,
                        animationSpec = tween(300, easing = FastOutSlowInEasing)
                    )
                }
            ) {
                SettingsLicencesScreen(navController = navController, viewModel = viewModel)
            }
            composable(
                route = "detail_screen/{url}",
                arguments = listOf(navArgument("url") { type = NavType.StringType }),
                enterTransition = {
                    fadeIn(animationSpec = tween(300, easing = FastOutSlowInEasing))
                },
                exitTransition = {
                    fadeOut(animationSpec = tween(300, easing = FastOutSlowInEasing))
                },
                popEnterTransition = {
                    fadeIn(animationSpec = tween(300, easing = FastOutSlowInEasing))
                },
                popExitTransition = {
                    fadeOut(animationSpec = tween(300, easing = FastOutSlowInEasing))
                }
            ) { backStackEntry ->
                val encodedUrl = backStackEntry.arguments?.getString("url") ?: ""
                val decodedUrl = URLDecoder.decode(encodedUrl, "UTF-8")
                DetailScreen(
                    navController = navController,
                    viewModel = viewModel,
                    url = decodedUrl,
                    sharedTransitionScope = this@SharedTransitionLayout,
                    animatedVisibilityScope = this
                )
            }
            composable(
                route = "bookmark_collection_detail/{listId}",
                arguments = listOf(navArgument("listId") { type = NavType.LongType }),
                enterTransition = {
                    slideInHorizontally(initialOffsetX = { it }, animationSpec = tween(300, easing = FastOutSlowInEasing)) + fadeIn(animationSpec = tween(300))
                },
                exitTransition = {
                    slideOutHorizontally(targetOffsetX = { -it }, animationSpec = tween(300, easing = FastOutSlowInEasing)) + fadeOut(animationSpec = tween(300))
                },
                popEnterTransition = {
                    slideInHorizontally(initialOffsetX = { -it }, animationSpec = tween(300, easing = FastOutSlowInEasing)) + fadeIn(animationSpec = tween(300))
                },
                popExitTransition = {
                    slideOutHorizontally(targetOffsetX = { it }, animationSpec = tween(300, easing = FastOutSlowInEasing)) + fadeOut(animationSpec = tween(300))
                }
            ) { backStackEntry ->
                val listId = backStackEntry.arguments?.getLong("listId") ?: -1L
                uk.sume.streamfolio.ui.screens.BookmarkCollectionDetailScreen(
                    navController = navController,
                    viewModel = viewModel,
                    listId = listId,
                    sharedTransitionScope = this@SharedTransitionLayout,
                    animatedVisibilityScope = this
                )
            }
        }
    }

        if (showSplit) {
            val paneModifier = Modifier
                .fillMaxSize()
                .padding(start = 80.dp + SPLIT_LIST_PANE_WIDTH_DP.dp)
            // Cross-fade between the Settings pane and the article pane so switching tabs does not swap
            // the right side instantly while the list is still sliding.
            AnimatedContent(
                targetState = showSettingsSplit,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(300)) },
                label = "splitPane"
            ) { isSettingsPane ->
                if (isSettingsPane) {
                    SettingsPane(viewModel = viewModel, modifier = paneModifier)
                } else {
                    ArticlePane(
                        navController = navController,
                        viewModel = viewModel,
                        modifier = paneModifier,
                        emptyBody = if (currentRoute == BottomTab.BOOKMARKS.route) {
                            "Open a collection on the left, then pick a story to read it here."
                        } else null
                    )
                }
            }
        }

        // Without a tab bar, content scrolls behind 3-button navigation, so tint that strip with the
        // app background to keep the buttons readable. Zero height with gesture navigation.
        if (!showBottomBar) {
            Spacer(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .windowInsetsBottomHeight(WindowInsets.tappableElement)
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.9f))
            )
        }

        if (showNavChrome) {
            val selectedTab = when (currentRoute) {
                BottomTab.SEARCH.route -> BottomTab.SEARCH
                BottomTab.BOOKMARKS.route, "bookmark_collection_detail/{listId}" -> BottomTab.BOOKMARKS
                BottomTab.SETTINGS.route -> BottomTab.SETTINGS
                else -> BottomTab.HOME
            }
            val onTabSelected: (BottomTab) -> Unit = { tab ->
                if (tab == BottomTab.BOOKMARKS && (currentRoute?.startsWith("bookmark_collection_detail") == true)) {
                    navController.popBackStack(BottomTab.BOOKMARKS.route, inclusive = false)
                } else if (currentRoute != tab.route) {
                    navController.navigate(tab.route) {
                        popUpTo(BottomTab.HOME.route) {
                            saveState = true
                        }
                        launchSingleTop = true
                        restoreState = true
                    }
                } else {
                    viewModel.triggerTabReset(tab.route)
                }
            }
            if (isWide) {
                AppNavRail(
                    selectedTab = selectedTab,
                    onTabSelected = onTabSelected,
                    modifier = Modifier.align(Alignment.CenterStart).fillMaxHeight()
                )
            } else {
                Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                    GlassmorphicNavBar(selectedTab = selectedTab, onTabSelected = onTabSelected)
                }
            }
        }
        val ttsPlaylist by viewModel.ttsPlaylist.collectAsState()
        val currentTtsArticleIndex by viewModel.currentTtsArticleIndex.collectAsState()
        val showMiniPlayer = currentRoute != null && 
                !currentRoute.startsWith("settings") && 
                currentRoute != "onboarding" &&
                ttsPlaylist.isNotEmpty() &&
                currentTtsArticleIndex != -1 &&
                currentTtsArticleIndex < ttsPlaylist.size


        val animatedBottomOffset by animateDpAsState(
            targetValue = if (showBottomBar) 88.dp else 20.dp,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessLow
            ),
            label = "miniPlayerBottomOffset"
        )

        AnimatedVisibility(
            visible = showMiniPlayer,
            enter = fadeIn(animationSpec = tween(300)) + slideInVertically(
                initialOffsetY = { it / 2 },
                animationSpec = spring(stiffness = Spring.StiffnessLow)
            ),
            exit = fadeOut(animationSpec = tween(300)) + slideOutVertically(
                targetOffsetY = { it / 2 },
                animationSpec = spring(stiffness = Spring.StiffnessLow)
            ),
            modifier = Modifier
                .align(if (showSplit) Alignment.BottomStart else Alignment.BottomCenter)
                .padding(start = if (showRail) 80.dp else 0.dp)
                .widthIn(max = if (showSplit) SPLIT_LIST_PANE_WIDTH_DP.dp else if (isWide) 720.dp else Dp.Unspecified)
        ) {
            TtsMiniPlayer(
                viewModel = viewModel,
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(bottom = animatedBottomOffset)
            )
        }

        // Immersive Apple Music-style Lyrics Visualizer Overlay
        val showLyricsVisualizer by viewModel.showLyricsVisualizer.collectAsState()
        AnimatedVisibility(
            visible = showLyricsVisualizer,
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing)
            ) + fadeIn(animationSpec = tween(400)),
            exit = slideOutVertically(
                targetOffsetY = { it },
                animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing)
            ) + fadeOut(animationSpec = tween(400)),
            modifier = Modifier.fillMaxSize()
        ) {
            TtsLyricsVisualizer(
                viewModel = viewModel,
                navController = navController,
                onDismiss = { viewModel.setShowLyricsVisualizer(false) }
            )
        }

        BookmarkToastBanner(
            viewModel = viewModel,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = if (showRail) 80.dp else 0.dp)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = if (showBottomBar) 88.dp else 24.dp)
        )
    }
}
}

// Saved is split on both the collection grid and a collection's article list, so every tab keeps the same
// column width and the tab transitions can slide like on a phone.
private val splitPaneRoutes = setOf(
    BottomTab.HOME.route,
    BottomTab.SEARCH.route,
    BottomTab.BOOKMARKS.route,
    "bookmark_collection_detail/{listId}",
    BottomTab.SETTINGS.route
)

private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabEnterTransition(durationMs: Int): EnterTransition {
    val bottomTabs = listOf(
        BottomTab.HOME.route,
        BottomTab.SEARCH.route,
        BottomTab.BOOKMARKS.route,
        BottomTab.SETTINGS.route
    )
    val initialRoute = initialState.destination.route ?: return fadeIn(animationSpec = tween(250))
    val targetRoute = targetState.destination.route ?: return fadeIn(animationSpec = tween(250))
    
    val initialIndex = bottomTabs.indexOf(initialRoute)
    val targetIndex = bottomTabs.indexOf(targetRoute)
    
    if (initialIndex == -1 || targetIndex == -1) return fadeIn(animationSpec = tween(250))
    
    val direction = if (targetIndex > initialIndex) {
        AnimatedContentTransitionScope.SlideDirection.Left
    } else {
        AnimatedContentTransitionScope.SlideDirection.Right
    }
    
    return slideIntoContainer(
        direction,
        animationSpec = tween(durationMs, easing = FastOutSlowInEasing)
    ) + fadeIn(animationSpec = tween(durationMs))
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabExitTransition(durationMs: Int): ExitTransition {
    val bottomTabs = listOf(
        BottomTab.HOME.route,
        BottomTab.SEARCH.route,
        BottomTab.BOOKMARKS.route,
        BottomTab.SETTINGS.route
    )
    val initialRoute = initialState.destination.route ?: return fadeOut(animationSpec = tween(250))
    val targetRoute = targetState.destination.route ?: return fadeOut(animationSpec = tween(250))
    
    val initialIndex = bottomTabs.indexOf(initialRoute)
    val targetIndex = bottomTabs.indexOf(targetRoute)
    
    if (initialIndex == -1 || targetIndex == -1) return fadeOut(animationSpec = tween(250))
    
    val direction = if (targetIndex > initialIndex) {
        AnimatedContentTransitionScope.SlideDirection.Left
    } else {
        AnimatedContentTransitionScope.SlideDirection.Right
    }
    
    return slideOutOfContainer(
        direction,
        animationSpec = tween(durationMs, easing = FastOutSlowInEasing)
    ) + fadeOut(animationSpec = tween(durationMs))
}

