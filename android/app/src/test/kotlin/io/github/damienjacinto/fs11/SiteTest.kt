package io.github.damienjacinto.fs11

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SiteTest {
    private fun embeds(answer: String) = Site("example.org", { url, referer ->
        assertEquals("https://example.org/engine/ajax/film_api.php?id=42", url)
        assertEquals("https://example.org/", referer)
        answer
    }).filmEmbeds("42")

    private fun page(html: String, category: Category = Category.FILMS, page: Int = 1, expectedUrl: String? = null) =
        Site("example.org", { url, _ ->
            if (expectedUrl != null) assertEquals(expectedUrl, url)
            html
        }).titles(category, page)

    @Test
    fun `titles are read with their posters`() {
        val html = """
            <a class="short-poster img-box with-mask" href="/index.php?newsid=1" alt="L&#039;Odyss&eacute;e  2"><i></i><img src="https://image.tmdb.org/1.jpg"></a>
            <a class="short-poster" href="/index.php?newsid=2" alt="Relative"><img src="/uploads/2.jpg"></a>
            <a class="short-poster" href="/index.php?newsid=3" alt="None"></a>
            <a class="short-poster" href="/index.php?newsid=1" alt="Again"></a>
            <a class="other" href="/index.php?newsid=4" alt="Not a title"></a>
            <a class="short-poster" href="/index.php?do=cat" alt="No number"></a>"""
        assertEquals(
            listOf(
                Title("1", "L'Odyssée 2", "https://image.tmdb.org/1.jpg", true),
                Title("2", "Relative", "https://example.org/uploads/2.jpg", true),
                Title("3", "None", null, true),
            ),
            page(html, Category.SERIES).titles,
        )
    }

    @Test
    fun `more pages follow only when a later one is linked`() {
        val html = """<a class="short-poster" href="/index.php?newsid=1" alt="A"></a>
            <a href="/index.php?cstart=2&amp;do=cat">2</a><a href="/index.php?cstart=3&amp;do=cat">3</a>"""
        assertEquals(true, page(html, page = 2).hasMore)
        assertEquals(false, page(html, page = 3).hasMore)
        assertEquals(TitlePage(emptyList(), false), page("""<a href="/index.php?cstart=2">2</a>"""))
    }

    @Test
    fun `pages have their own address`() {
        page("", Category.TOP_SERIES, 1, "https://example.org/index.php?do=cat&category=s-tv")
        page("", Category.TOP_SERIES, 2, "https://example.org/index.php?cstart=2&do=cat&category=s-tv")
    }

    @Test
    fun `known players are kept in order`() {
        val answer = """{"players":{"dood":{"default":"https://d/1"},"uqload":{"default":"https://u/1"},
            "vidzy":{"default":"https://v/1","vostfr":"https://v/2"}}}"""
        assertEquals(listOf(Provider.VIDZY to "https://v/1", Provider.UQLOAD to "https://u/1"), embeds(answer).toList())
    }

    @Test
    fun `missing players are left out`() {
        assertEquals(emptyMap<Provider, String>(), embeds("""{"players":[]}"""))
        assertEquals(emptyMap<Provider, String>(), embeds("""{"players":{"vidzy":{"default":""},"uqload":[]}}"""))
    }

    @Test
    fun `an answer that is not JSON is an error`() {
        assertThrows(IOException::class.java) { embeds("<html>Just a moment</html>") }
    }
}
