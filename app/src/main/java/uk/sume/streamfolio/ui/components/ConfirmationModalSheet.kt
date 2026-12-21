package uk.sume.streamfolio.ui.components

import uk.sume.streamfolio.ui.theme.cornerShape

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The one confirmation pattern for destructive or interruptive decisions, built on [AppBottomSheet]:
 * - Shared header (tinted circle icon + title)
 * - Subtle body text with line height
 * - Vertical CTA stack (pill buttons, 48dp): primary, optional outlined secondary, optional text tertiary
 * - Animated dismissal; [onPrimaryClick] / [onSecondaryClick] / [onTertiaryClick] run after the sheet hides,
 *   then [onDismiss] runs. Scrim / back dismissal calls only [onDismiss].
 */
@Composable
fun ConfirmationModalSheet(
    title: String,
    message: String,
    onDismiss: () -> Unit,
    icon: ImageVector = Icons.Default.Delete,
    iconTint: Color = MaterialTheme.colorScheme.error,
    @Suppress("UNUSED_PARAMETER") iconBgColor: Color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
    primaryButtonText: String = "Delete",
    primaryButtonColor: Color = MaterialTheme.colorScheme.error,
    primaryButtonTextColor: Color = Color.Unspecified,
    onPrimaryClick: () -> Unit,
    secondaryButtonText: String? = "Cancel",
    onSecondaryClick: (() -> Unit)? = null,
    secondaryButtonColor: Color = MaterialTheme.colorScheme.error,
    isSecondaryOutlined: Boolean = false,
    tertiaryButtonText: String? = null,
    onTertiaryClick: (() -> Unit)? = null
) {
    AppBottomSheet(
        onDismissRequest = onDismiss,
        title = title,
        icon = icon,
        iconTint = iconTint
    ) { dismiss ->
        // Body Text
        Text(
            text = message,
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            lineHeight = 20.sp
        )

        Spacer(modifier = Modifier.height(24.dp))

        // CTA Buttons Stack
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Primary Action Button
            Button(
                onClick = { dismiss { onPrimaryClick() } },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = cornerShape(24.dp),
                colors = ButtonDefaults.buttonColors(containerColor = primaryButtonColor)
            ) {
                Text(primaryButtonText, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = primaryButtonTextColor.takeOrElse { contentColorFor(primaryButtonColor) })
            }

            // Secondary Action Button (if provided)
            if (secondaryButtonText != null) {
                if (isSecondaryOutlined) {
                    OutlinedButton(
                        onClick = { dismiss { onSecondaryClick?.invoke() } },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = cornerShape(24.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = secondaryButtonColor),
                        border = BorderStroke(1.dp, secondaryButtonColor.copy(alpha = 0.4f))
                    ) {
                        Text(secondaryButtonText, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    OutlinedButton(
                        onClick = { dismiss { onSecondaryClick?.invoke() } },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = cornerShape(24.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f))
                    ) {
                        Text(secondaryButtonText, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Tertiary Text Button (if provided)
            if (tertiaryButtonText != null) {
                TextButton(
                    onClick = { dismiss { onTertiaryClick?.invoke() } },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                ) {
                    Text(
                        text = tertiaryButtonText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    )
                }
            }
        }
    }
}
