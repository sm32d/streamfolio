package uk.sume.streamfolio.ui.screens.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import uk.sume.streamfolio.ui.components.CardDivider
import uk.sume.streamfolio.ui.components.InfoNote
import uk.sume.streamfolio.ui.components.SectionLabel
import uk.sume.streamfolio.ui.components.SettingsCard
import uk.sume.streamfolio.ui.components.SettingsRow
import uk.sume.streamfolio.ui.components.SubPageTopBar
import uk.sume.streamfolio.ui.theme.getThemeBackgroundBrush
import uk.sume.streamfolio.ui.viewmodel.NewsViewModel

private data class Library(val name: String, val licence: String, val url: String)

/**
 * Direct dependencies declared in `app/build.gradle.kts` and `gradle/libs.versions.toml`.
 * Their own dependencies carry their own notices; keep this list in step with the build files.
 */
private val libraries = listOf(
    Library("AndroidX", "Apache License 2.0 · Core, Room, Navigation, WorkManager and more", "https://developer.android.com/jetpack/androidx"),
    Library("Jetpack Compose and Material 3", "Apache License 2.0", "https://developer.android.com/jetpack/compose"),
    Library("Coil", "Apache License 2.0", "https://github.com/coil-kt/coil"),
    Library("OkHttp", "Apache License 2.0", "https://github.com/square/okhttp"),
    Library("jsoup", "MIT License", "https://github.com/jhy/jsoup"),
    Library("Google ML Kit", "ML Kit Terms of Service · Translate, Language ID, Summarization", "https://developers.google.com/ml-kit/terms"),
    Library("Playfair Display, Source Serif 4 and Inter (fonts, Broadsheet theme)", "SIL Open Font Licence 1.1", "https://openfontlicense.org")
)

@Composable
fun SettingsLicencesScreen(navController: NavController, viewModel: NewsViewModel) {
    val context = LocalContext.current
    fun open(url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            viewModel.showInfoToast("Could not open link", Icons.Default.Code)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(getThemeBackgroundBrush())
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 120.dp)
        ) {
            SubPageTopBar(title = "Open-source licences", onBack = { navController.popBackStack() })

            Spacer(modifier = Modifier.height(12.dp))
            SectionLabel("StreamFolio")
            Spacer(modifier = Modifier.height(10.dp))
            SettingsCard {
                SettingsRow(
                    icon = Icons.Default.Gavel,
                    iconBg = MaterialTheme.colorScheme.primary,
                    title = "GNU General Public License v3.0",
                    subtitle = "StreamFolio is free software. Read the licence and the source.",
                    external = true,
                    onClick = { open("https://github.com/sm32d/streamfolio/blob/master/LICENSE") }
                )
            }

            Spacer(modifier = Modifier.height(28.dp))
            SectionLabel("Libraries we use")
            Spacer(modifier = Modifier.height(10.dp))
            SettingsCard {
                libraries.forEachIndexed { index, lib ->
                    if (index > 0) CardDivider()
                    SettingsRow(
                        icon = Icons.Default.Code,
                        iconBg = MaterialTheme.colorScheme.primary,
                        title = lib.name,
                        subtitle = lib.licence,
                        external = true,
                        onClick = { open(lib.url) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            InfoNote("Libraries bring their own dependencies, each under its own licence. The full list is in the app's build files on GitHub.")
        }
    }
}
