package io.github.damienjacinto.fs11

import org.junit.Assert.assertEquals
import org.junit.Test

private const val DAY = 86_400_000L

class WatchingTest {
    private val film = Title("1", "Film", "https://example.org/1.jpg", isSeries = false)
    private val season = Title("2", "Série - Saison 1", null, isSeries = true)

    @Test
    fun `the last title started comes first, once`() {
        val watched = emptyList<Watched>().with(film, 1).with(season, 2).with(film, 3)
        assertEquals(listOf(Watched(film, 3), Watched(season, 2)), watched)
    }

    @Test
    fun `only the last days are shown, but 30 are kept`() {
        val now = 100 * DAY
        val watched = emptyList<Watched>().with(film, now - 31 * DAY).with(season, now - 10 * DAY)
        assertEquals(emptyList<Watched>(), watched.since(5, now))
        assertEquals(listOf(season), watched.since(15, now).map { it.title })
        val other = Title("3", "Autre", null, isSeries = false)
        assertEquals(listOf(other, season), watched.with(other, now).map { it.title })
    }

    @Test
    fun `titles are read back as saved`() {
        val watched = listOf(Watched(film, 1_700_000_000_000), Watched(season, 5))
        assertEquals(watched, readWatched(writeWatched(watched)))
        assertEquals(emptyList<Watched>(), readWatched(null))
    }
}
