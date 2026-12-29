package io.github.damienjacinto.fs11

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

// TVs can crop the edges of the screen
internal val EDGE_X = 48.dp
internal val EDGE_Y = 27.dp

// Same colors as the desktop app
private val COLORS = darkColorScheme(
    primary = Color(0xFFE94560),
    tertiary = Color(0xFF2DD4A7), // of the other side
    onPrimary = Color.White,
    background = Color(0xFF1A1A2E),
    onBackground = Color(0xFFEEEEEE),
    surface = Color(0xFF16213E),
    onSurface = Color(0xFFEEEEEE),
    surfaceVariant = Color(0xFF0F3460),
    onSurfaceVariant = Color(0xFF99BBBB),
    border = Color.White,
)

// The other side of the app must not be taken for this one
private val ANIME_COLORS = darkColorScheme(
    primary = Color(0xFF2DD4A7),
    tertiary = Color(0xFFE94560),
    onPrimary = Color(0xFF06231C),
    background = Color(0xFF0A1F1C),
    onBackground = Color(0xFFEEEEEE),
    surface = Color(0xFF10302B),
    onSurface = Color(0xFFEEEEEE),
    surfaceVariant = Color(0xFF1B4F46),
    onSurfaceVariant = Color(0xFF99BBBB),
    border = Color.White,
)

/** The colors of the app, and its texts in the language chosen. */
@Composable
fun Fs11Theme(content: @Composable () -> Unit) {
    val base = LocalContext.current
    val context = remember(base, base.settings.language, LocalConfiguration.current) { base.inChosenLanguage() }
    CompositionLocalProvider(
        LocalContext provides context,
        LocalResources provides context.resources,
        LocalConfiguration provides context.resources.configuration,
    ) {
        MaterialTheme(colorScheme = if (base.isAnime) ANIME_COLORS else COLORS) { content() }
    }
}

/** Names come from the site in French; only "Saison N" can be translated. */
internal fun Context.displayName(name: String): String {
    if (name.isEmpty()) return getString(R.string.untitled)
    val match = SEASON.find(name) ?: return name
    return name.replaceRange(match.range, getString(R.string.season, match.groupValues[1]))
}

@Composable
internal fun displayName(name: String): String = LocalContext.current.displayName(name)
