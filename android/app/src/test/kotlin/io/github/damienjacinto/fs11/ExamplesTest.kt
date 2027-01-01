package io.github.damienjacinto.fs11

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExamplesTest {
    private fun all(category: Category, filter: Filter? = null, order: Order = Order.NEWEST) =
        generateSequence(1) { it + 1 }.map { Examples.titles(category, filter, order, it) }
            .run { takeWhile { it.hasMore }.toList() + first { !it.hasMore } }.flatMap { it.titles }

    @Test
    fun `lists have pages, orders and genres`() {
        val films = all(Category.CHILDREN_FILMS)
        assertEquals(20, films.distinctBy { it.id }.size)
        assertEquals(films.toSet(), all(Category.CHILDREN_FILMS, order = Order.TOP_RATED).toSet())
        assertTrue(all(Category.CHILDREN_FILMS, Genre.COMEDY).size in 1..19)
        assertTrue(films.all { it.isExample && it.image != null })
        // The desktop app has the same ones
        val desktop = File("../../gui/children.js").readText()
        for (title in films + all(Category.CHILDREN_SERIES)) assertTrue(title.name, "\"${title.seriesName ?: title.name}\"" in desktop)
    }

    @Test
    fun `seasons follow each other`() {
        val (first, second, third) = Examples.seasons(Examples.search("mila des etoiles", 1).titles.first())
        assertEquals(second, Examples.seasonAfter(first))
        assertEquals(null, Examples.seasonAfter(third))
        assertEquals(second to 1, Examples.next(first, Version.VF, 8)?.let { (season, episode) -> season to episode.number })
        assertFalse(Examples.search("rien de tel", 1).hasMore)
    }
}
