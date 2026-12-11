package uk.sume.streamfolio.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import uk.sume.streamfolio.ui.viewmodel.NewsViewModel

/**
 * The right-hand pane of the two-pane layout (wide windows on Home, Search and Saved): the selected
 * story in the same reader as the full-screen route, or a quiet "Select a story" state.
 *
 * It owns its own [SharedTransitionLayout], so the list's card-to-hero shared-element transition
 * (which belongs to the full-screen route) never tries to fly across the two panes.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun ArticlePane(
    navController: NavController,
    viewModel: NewsViewModel,
    modifier: Modifier = Modifier,
    // Replaces the default empty-state line, e.g. on the Saved collection grid.
    emptyBody: String? = null
) {
    val selectedUrl by viewModel.splitSelectedUrl.collectAsState()

    // System back closes the open story first, like the X button, before leaving the screen.
    androidx.activity.compose.BackHandler(enabled = selectedUrl != null) {
        viewModel.selectSplitArticle(null)
    }

    Box(modifier = modifier) {
        // Hairline between the list and the reader.
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .width(1.dp)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
        )
        Box(modifier = Modifier.fillMaxSize().padding(start = 1.dp)) {
            SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
                AnimatedContent(
                    targetState = selectedUrl,
                    transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) },
                    label = "articlePane"
                ) { url ->
                    if (url == null) {
                        NoStorySelected(emptyBody)
                    } else {
                        DetailScreen(
                            navController = navController,
                            viewModel = viewModel,
                            url = url,
                            sharedTransitionScope = this@SharedTransitionLayout,
                            animatedVisibilityScope = this@AnimatedContent,
                            embedded = true
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NoStorySelected(body: String? = null) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Outlined.Newspaper,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
            modifier = Modifier.size(40.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Select a story",
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = body ?: "Pick a headline from the list to read it here.",
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            textAlign = TextAlign.Center
        )
    }
}
