package uk.sume.streamfolio.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp

/**
 * Fades the trailing (right) edge of a horizontally scrolling row so clipped chips read as
 * "more to scroll" instead of a cut-off label. Uses a DstIn mask, so it works over any background.
 */
fun Modifier.fadingEndEdge(width: Dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val fadePx = width.toPx()
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Black, Color.Transparent),
                startX = size.width - fadePx,
                endX = size.width
            ),
            blendMode = BlendMode.DstIn
        )
    }
