package io.github.damienjacinto.fs11

import org.junit.Assert.assertEquals
import org.junit.Test

private const val DAY = 86_400_000L

class WatchingTest {
    private val film = Title("1", "Film", "https://example.org/1.jpg", isSeries = false)
    private val season = Title("2", "Série - Saison 1", null, isSeries = true)

    @Test
    fun `the last title started comes first, once`() {
        val watched = emptyList<Watched>().with(Watched(film, 1)).with(Watched(season, 2)).with(Watched(film, 3))
        assertEquals(listOf(Watched(film, 3), Watched(season, 2)), watched)
    }

    @Test
    fun `only the last days are shown, but 30 are kept`() {
        val now = 100 * DAY
        val watched = emptyList<Watched>().with(Watched(film, now - 31 * DAY)).with(Watched(season, now - 10 * DAY))
        assertEquals(emptyList<Watched>(), watched.since(5, now))
        assertEquals(listOf(season), watched.since(15, now).map { it.title })
        val other = Title("3", "Autre", null, isSeries = false)
        assertEquals(listOf(other, season), watched.with(Watched(other, now)).map { it.title })
    }

    @Test
    fun `a series is only there once, at the last season watched`() {
        val next = Title("4", "SÉRIE - Saison 2", null, isSeries = true)
        val watched = emptyList<Watched>().with(Watched(season, 1, Version.VF, 8)).with(Watched(film, 2)).with(Watched(next, 3, Version.VF, 1))
        assertEquals(listOf(Watched(next, 3, Version.VF, 1), Watched(film, 2)), watched)
        assertEquals(1, readWatched(writeWatched(listOf(Watched(season, 1), Watched(next, 1)))).size)
        // Films are never grouped
        assertEquals("5", Title("5", "Film - Saison 1", null, isSeries = false).seriesKey)
    }

    @Test
    fun `titles are read back as saved`() {
        val watched = listOf(Watched(film, 1_700_000_000_000), Watched(season, 5, Version.VOSTFR, 12))
        assertEquals(watched, readWatched(writeWatched(watched)))
        assertEquals(emptyList<Watched>(), readWatched(null))
    }
}
