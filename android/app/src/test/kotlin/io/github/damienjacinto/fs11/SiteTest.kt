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
