package io.github.damienjacinto.fs11

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

// TVs can crop the edges of the screen
internal val EDGE_X = 48.dp
internal val EDGE_Y = 27.dp

/** The themes of the app: five for each of its sides, the first one being the default. The desktop app has the same ones. */
enum class AppTheme(
    @param:StringRes val label: Int,
    val isAnime: Boolean,
    background: Long,
    surface: Long,
    line: Long,
    accent: Long,
    onAccent: Long,
    muted: Long,
) {
    MIDNIGHT(R.string.theme_midnight, false, 0xFF1A1A2E, 0xFF16213E, 0xFF0F3460, 0xFFE94560, 0xFFFFFFFF, 0xFF99BBBB),
    GRAPHITE(R.string.theme_graphite, false, 0xFF232427, 0xFF2D2F33, 0xFF43464C, 0xFFC4C8D0, 0xFF232427, 0xFFA9ADB5),
    SLATE(R.string.theme_slate, false, 0xFF21272E, 0xFF2B333C, 0xFF41505E, 0xFF9DB8D2, 0xFF1B2630, 0xFFA5B3C0),
    SAND(R.string.theme_sand, false, 0xFF2A2623, 0xFF35302C, 0xFF524A42, 0xFFD6BFA3, 0xFF2E2519, 0xFFB8ACA0),
    CHARCOAL(R.string.theme_charcoal, false, 0xFF121212, 0xFF1E1E1E, 0xFF333333, 0xFFE94560, 0xFFFFFFFF, 0xFFAAAAAA),
    JADE(R.string.theme_jade, true, 0xFF0A1F1C, 0xFF10302B, 0xFF1B4F46, 0xFF2DD4A7, 0xFF06231C, 0xFF99BBBB),
    SAKURA(R.string.theme_sakura, true, 0xFF2A2428, 0xFF362E33, 0xFF554650, 0xFFDBAEBF, 0xFF33212A, 0xFFBDADB5),
    LAVENDER(R.string.theme_lavender, true, 0xFF26252D, 0xFF31303A, 0xFF4C4A5C, 0xFFB9B0D9, 0xFF252138, 0xFFAEABBD),
    SAGE(R.string.theme_sage, true, 0xFF232825, 0xFF2E3531, 0xFF45524B, 0xFFA9C7B0, 0xFF1D2A22, 0xFFA7B3AB),
    CHARCOAL_ANIME(R.string.theme_charcoal, true, 0xFF121212, 0xFF1E1E1E, 0xFF333333, 0xFF2DD4A7, 0xFF06231C, 0xFFAAAAAA),
    ;

    val background = Color(background)
    val surface = Color(surface)
    val line = Color(line)
    val accent = Color(accent)
    val onAccent = Color(onAccent)
    val muted = Color(muted)

    companion object {
        /** Those of a side of the app. */
        fun of(isAnime: Boolean) = entries.filter { it.isAnime == isAnime }
    }
}

/** [other] is the theme of the other side of the app, whose name has its color. */
private fun colorsOf(theme: AppTheme, other: AppTheme) = darkColorScheme(
    primary = theme.accent,
    tertiary = other.accent,
    onPrimary = theme.onAccent,
    secondaryContainer = lerp(theme.line, theme.muted, 0.25f), // behind the current category
    background = theme.background,
    onBackground = TEXT,
    surface = theme.surface,
    onSurface = TEXT,
    surfaceVariant = theme.line,
    onSurfaceVariant = theme.muted,
    border = Color.White,
)

private val TEXT = Color(0xFFEEEEEE)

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
        MaterialTheme(colorScheme = colorsOf(base.settings.theme, base.otherTheme)) { content() }
    }
}

/** Names come from the site in French; only "Saison N" can be translated. */
internal fun Context.displayName(name: String): String {
    if (name.isEmpty()) return getString(R.string.untitled)
    val match = SEASON.find(name) ?: return name
    return name.replaceRange(match.range, getString(R.string.season, match.groupValues[1]))
}

/** "Episode 5", or the name that the site gives it, which can be another number. */
internal fun Context.episodeName(episode: Episode): String {
    val label = episode.label ?: episode.number.toString()
    return if (label.first().isDigit()) getString(R.string.episode, label) else label
}

@Composable
internal fun displayName(name: String): String = LocalContext.current.displayName(name)
