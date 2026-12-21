package uk.sume.streamfolio.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uk.sume.streamfolio.R

/**
 * Optional "Broadsheet" newspaper theme (Settings > Preferences). The blue theme stays the default;
 * this file holds everything that differs: newsprint/ink/oxblood colours, serif type, near-square corners.
 */

/** True while the Broadsheet theme is active; screens can read it for look-specific choices. */
val LocalBroadsheet = staticCompositionLocalOf { false }

/** Multiplier for hard-coded corner radii: 1 for the default theme, small for Broadsheet. */
val LocalCornerScale = staticCompositionLocalOf { 1f }

/** Corner shape that follows the active theme. Use instead of RoundedCornerShape(n.dp) for card/button radii. */
@Composable
fun cornerShape(radius: Dp): RoundedCornerShape = RoundedCornerShape(radius * LocalCornerScale.current)

internal const val BroadsheetCornerScale = 0.1f

private val BsOxblood = Color(0xFF9B1B1B)
private val BsInkGrey = Color(0xFF5B534A)
private val BsOchre = Color(0xFF8A5A00)
private val BsOxbloodOnDark = Color(0xFFE0675F)
private val BsInkBlack = Color(0xFF161412)
private val BsPaperText = Color(0xFFEFE8D8)
private val BsSecondaryOnDark = Color(0xFFB8AFA0)
private val BsOchreOnDark = Color(0xFFD9A441)

internal val BroadsheetLightColors = lightColorScheme(
    primary = BsOxblood,
    secondary = BsInkGrey,
    tertiary = BsOchre,
    error = Color(0xFFB3261E),
    background = Color(0xFFF5F0E4),
    surface = Color(0xFFFBF8F0),
    onPrimary = Color.White,
    onSecondary = Color.White,
    onTertiary = Color.White,
    onError = Color.White,
    onBackground = Color(0xFF16130F),
    onSurface = Color(0xFF16130F),
    surfaceVariant = Color(0xFFE9E1CF),
    onSurfaceVariant = BsInkGrey,
    primaryContainer = Color(0xFFF0D5CF),
    onPrimaryContainer = Color(0xFF4A0E0E),
    secondaryContainer = Color(0xFFE9E1CF),
    onSecondaryContainer = Color(0xFF2B2620),
    tertiaryContainer = Color(0xFFF1E2BF),
    onTertiaryContainer = Color(0xFF3A2800),
    outline = Color(0xFF8A8070),
    outlineVariant = Color(0xFFCFC6B3)
)

internal val BroadsheetDarkColors = darkColorScheme(
    primary = BsOxbloodOnDark,
    secondary = BsSecondaryOnDark,
    tertiary = BsOchreOnDark,
    error = Color(0xFFFF8A80),
    background = BsInkBlack,
    surface = Color(0xFF1F1C19),
    onPrimary = BsInkBlack,
    onSecondary = BsInkBlack,
    onTertiary = BsInkBlack,
    onError = BsInkBlack,
    onBackground = BsPaperText,
    onSurface = BsPaperText,
    surfaceVariant = Color(0xFF2C2823),
    onSurfaceVariant = BsSecondaryOnDark,
    primaryContainer = Color(0xFF5C1A18),
    onPrimaryContainer = Color(0xFFF7D9D5),
    secondaryContainer = Color(0xFF3A352E),
    onSecondaryContainer = Color(0xFFE6DFD0),
    tertiaryContainer = Color(0xFF4A3710),
    onTertiaryContainer = Color(0xFFF1DFB0),
    outline = Color(0xFF7A7164),
    outlineVariant = Color(0xFF3A352E)
)

internal val BroadsheetShapes = Shapes(
    extraSmall = RoundedCornerShape(0.dp),
    small = RoundedCornerShape(2.dp),
    medium = RoundedCornerShape(2.dp),
    large = RoundedCornerShape(4.dp),
    extraLarge = RoundedCornerShape(4.dp)
)

// Bundled variable fonts in res/font (SIL Open Font Licence 1.1); nothing is fetched at runtime.
@OptIn(ExperimentalTextApi::class)
private fun variable(resId: Int, vararg weights: FontWeight): FontFamily = FontFamily(
    weights.map { w -> Font(resId, weight = w, variationSettings = FontVariation.Settings(FontVariation.weight(w.weight))) }
)

val BroadsheetHeadlineFamily: FontFamily = variable(R.font.playfair_display, FontWeight.Normal, FontWeight.Bold, FontWeight.Black)
val BroadsheetBodyFamily: FontFamily = variable(R.font.source_serif_4, FontWeight.Normal, FontWeight.SemiBold, FontWeight.Bold)
val BroadsheetLabelFamily: FontFamily = variable(R.font.inter, FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold)

private val Base = Typography()

internal val BroadsheetTypography = Typography(
    displayLarge = Base.displayLarge.copy(fontFamily = BroadsheetHeadlineFamily, fontWeight = FontWeight.Black),
    displayMedium = Base.displayMedium.copy(fontFamily = BroadsheetHeadlineFamily, fontWeight = FontWeight.Black),
    displaySmall = Base.displaySmall.copy(fontFamily = BroadsheetHeadlineFamily, fontWeight = FontWeight.Bold),
    headlineLarge = Base.headlineLarge.copy(fontFamily = BroadsheetHeadlineFamily, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
    headlineMedium = Base.headlineMedium.copy(fontFamily = BroadsheetHeadlineFamily, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
    headlineSmall = Base.headlineSmall.copy(fontFamily = BroadsheetHeadlineFamily, fontWeight = FontWeight.Bold),
    titleLarge = Base.titleLarge.copy(fontFamily = BroadsheetHeadlineFamily, fontWeight = FontWeight.Bold),
    titleMedium = Base.titleMedium.copy(fontFamily = BroadsheetHeadlineFamily, fontWeight = FontWeight.Bold),
    titleSmall = Base.titleSmall.copy(fontFamily = BroadsheetHeadlineFamily, fontWeight = FontWeight.Bold),
    bodyLarge = TextStyle(
        fontFamily = BroadsheetBodyFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.2.sp
    ),
    bodyMedium = Base.bodyMedium.copy(fontFamily = BroadsheetBodyFamily),
    bodySmall = Base.bodySmall.copy(fontFamily = BroadsheetLabelFamily),
    labelLarge = Base.labelLarge.copy(fontFamily = BroadsheetLabelFamily, fontWeight = FontWeight.SemiBold),
    labelMedium = Base.labelMedium.copy(fontFamily = BroadsheetLabelFamily, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp),
    labelSmall = Base.labelSmall.copy(fontFamily = BroadsheetLabelFamily, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp)
)

/** Broadsheet masthead: centred title, double rule, and a dateline (date left, current section right). */
@Composable
fun BroadsheetMasthead(date: String, section: String, modifier: Modifier = Modifier) {
    val ink = MaterialTheme.colorScheme.onBackground
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier = modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 12.dp)) {
        Text(
            text = "StreamFolio",
            style = MaterialTheme.typography.displaySmall,
            color = ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(ink))
        Spacer(Modifier.height(2.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(ink))
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(date.uppercase(), style = MaterialTheme.typography.labelSmall, color = muted)
            Text(section.uppercase(), style = MaterialTheme.typography.labelSmall, color = muted)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(ink))
    }
}

/** Broadsheet section heading: heavy rule above a tracked small-caps label. */
@Composable
fun BroadsheetSectionHeading(text: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp)) {
        Box(Modifier.fillMaxWidth().height(2.dp).background(MaterialTheme.colorScheme.onBackground))
        Spacer(Modifier.height(6.dp))
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 1.4.sp),
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

/** Hairline under a list row, used by the Broadsheet ruled-row layout. */
fun Modifier.broadsheetRowRule(color: Color): Modifier = this.drawBehind {
    drawLine(color, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.dp.toPx())
}
