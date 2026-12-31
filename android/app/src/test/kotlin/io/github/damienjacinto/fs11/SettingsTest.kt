package io.github.damienjacinto.fs11

import androidx.compose.ui.graphics.toArgb
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsTest {
    @Test
    fun `favorites are read back as they were saved`() {
        val titles = listOf(
            Title("1", "L'\"Été\" - Saison 2", "https://p/1", isSeries = true),
            Title("2", "", null, isSeries = false),
        )
        assertEquals(titles, readTitles(writeTitles(titles)))
        assertEquals(emptyList<Title>(), readTitles(null))
    }

    @Test
    fun `the first player comes first, and is alone without backup`() {
        val both = mapOf(Provider.VIDZY to "v", Provider.UQLOAD to "u")
        val vidzy = Provider.VIDZY to "v"
        val uqload = Provider.UQLOAD to "u"
        assertEquals(listOf(vidzy, uqload), playersToTry(both, Provider.VIDZY, backup = true))
        assertEquals(listOf(uqload, vidzy), playersToTry(both, Provider.UQLOAD, backup = true))
        assertEquals(listOf(uqload), playersToTry(both, Provider.UQLOAD, backup = false))
        // A video that is only on the other player can still be played
        assertEquals(listOf(vidzy), playersToTry(mapOf(vidzy), Provider.UQLOAD, backup = false))
        assertEquals(emptyList<Any>(), playersToTry(emptyMap<Provider, String>(), Provider.VIDZY, backup = false))
    }

    @Test
    fun `each side has its themes`() {
        for (isAnime in listOf(false, true)) assertEquals(5, AppTheme.of(isAnime).size)
        assertEquals(AppTheme.MIDNIGHT, AppTheme.of(isAnime = false).first())
        assertEquals(AppTheme.JADE, AppTheme.of(isAnime = true).first())
        // The desktop app has the same colors
        val (stream, anime) = File("../../gui/themes.js").readText().substringAfter("  stream: {").split("  anime: {")
        for (theme in AppTheme.entries) {
            val name = theme.name.lowercase().removeSuffix("_anime")
            val line = (if (theme.isAnime) anime else stream).lines().single { it.trim().startsWith("$name: {") }
            for (color in listOf(theme.background, theme.surface, theme.line, theme.accent, theme.muted)) {
                val code = "#%06x".format(color.toArgb() and 0xFFFFFF)
                assertTrue("$theme $code", code in line)
            }
        }
    }
}
