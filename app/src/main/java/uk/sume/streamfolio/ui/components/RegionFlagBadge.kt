package uk.sume.streamfolio.ui.components

import uk.sume.streamfolio.ui.theme.cornerShape

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Flag emoji for a two-letter region code in a tonal rounded square. The flag is built from the code's
 * regional-indicator symbols, so it needs no lookup. Decorative: the country name is always shown beside it.
 */
@Composable
fun RegionFlagBadge(code: String, modifier: Modifier = Modifier, size: Dp = 32.dp) {
    Box(
        modifier = modifier
            .size(size)
            .clip(cornerShape(10.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f))
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = flagEmoji(code),
            fontSize = (size.value * 0.52f).sp
        )
    }
}

/** "SG" -> flag emoji built from regional indicator code points. Falls back to the upper-cased code. */
fun flagEmoji(code: String): String {
    val upper = code.trim().uppercase()
    if (upper.length != 2 || upper.any { it !in 'A'..'Z' }) return upper
    return upper.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
}