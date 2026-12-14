package uk.sume.streamfolio.ui.components

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** Horizontal gutter shared by every sheet so titles, fields and buttons line up across the app. */
private val SheetGutter = 24.dp

/**
 * The single shell for every modal bottom sheet in the app.
 *
 * Owns what must not drift between sheets: theme corner radius (extra-large top corners), drag handle,
 * navigation-bar (and optional IME) inset, 24dp gutters, and one header style
 * (40dp tinted circle icon + 20sp bold title + optional subtitle + optional trailing action).
 *
 * [content] receives `dismiss`, which animates the sheet away and then runs the given action followed
 * by [onDismissRequest]. Use it for buttons that close the sheet; use [onDismissRequest] directly
 * for scrim / back / drag dismissal.
 *
 * @param padContent when false the body is laid out edge to edge (the caller supplies its own gutters),
 *   which lets lists and search fields run full width. The header always keeps the gutter.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppBottomSheet(
    onDismissRequest: () -> Unit,
    title: String? = null,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    titleMaxLines: Int = 2,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
    scrollable: Boolean = false,
    imePadding: Boolean = false,
    padContent: Boolean = true,
    content: @Composable ColumnScope.(dismiss: (afterHide: () -> Unit) -> Unit) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    val dismiss: (() -> Unit) -> Unit = { afterHide ->
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            afterHide()
            onDismissRequest()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        // Default shape is the theme's extra-large top corners (BottomSheetDefaults.ExpandedShape).
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        // The sheet has its own window, which keeps Android's navigation-bar scrim unless told otherwise.
        val view = LocalView.current
        SideEffect {
            val window = ((view as? DialogWindowProvider) ?: (view.parent as? DialogWindowProvider))?.window
            if (window != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced = false
            }
        }
        var body = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
        if (imePadding) body = body.imePadding()
        if (scrollable) body = body.verticalScroll(rememberScrollState())
        body = body.padding(bottom = 24.dp)

        Column(modifier = body) {
            if (title != null) {
                SheetHeader(
                    title = title,
                    subtitle = subtitle,
                    icon = icon,
                    iconTint = iconTint,
                    titleMaxLines = titleMaxLines,
                    subtitleColor = subtitleColor
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
            Column(
                modifier = if (padContent) Modifier.fillMaxWidth().padding(horizontal = SheetGutter) else Modifier.fillMaxWidth()
            ) {
                content(dismiss)
            }
        }
    }
}

@Composable
private fun SheetHeader(
    title: String,
    subtitle: String?,
    icon: ImageVector?,
    iconTint: Color,
    titleMaxLines: Int,
    subtitleColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = SheetGutter, end = SheetGutter),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(iconTint.copy(alpha = 0.12f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 20.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = titleMaxLines,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = subtitleColor
                )
            }
        }
    }
}

/**
 * The single dropdown-menu style for the app: theme `large` shape, surface container, soft shadow and a
 * hairline border so the menu separates from the scrim-less page behind it in both themes.
 */
@Composable
fun AppDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 8.dp,
        shadowElevation = 16.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
        content = content
    )
}
