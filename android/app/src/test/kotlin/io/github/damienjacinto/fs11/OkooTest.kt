package io.github.damienjacinto.fs11

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** With pages made like those of france.tv: nothing here reaches the site. */
class OkooTest {
    private val hosts = OkooHosts(site = "https://tv/", yatta = "https://yatta", player = "https://player")
    private val asked = mutableListOf<String>()

    private fun card(path: String, name: String) =
        """<a data-card-link="true" class="c" href="/$path/"><img src="https://medias.france.tv/a/400x0/p.jpg"><span>$name</span></a>"""

    private val pages = mapOf(
        "https://tv/enfants/" to "<h2>Dessins animés</h2>${card("enfants/a/renards", "Les Petits Renards")}${card("enfants/b/zou", "Zou &amp; moi")}" +
            """<h2 class="x">Films</h2><a data-card-link="true" href="/enfants/b/voyage/1-voyage.html"><span>Le Voyage</span></a>""" +
            "<h2>Podcasts</h2>${card("enfants/podcast", "Histoires")}",
        "https://tv/enfants/trois-cinq-ans/" to "<h2>Séries animées</h2>${card("enfants/a/renards", "Les Petits Renards")}${card("enfants/podcast", "Histoires")}",
        "https://tv/enfants/six-huit-ans/" to "<h2>Dessins animés</h2>${card("enfants/b/zou", "Zou &amp; moi")}" +
            """<h2>Les épisodes</h2><a data-card-link="true" href="/enfants/b/zou/2-episode.html"><span>Un épisode</span></a>""",
        "https://tv/enfants/neuf-douze-ans/" to "<h2>Rien</h2>",
        "https://tv/enfants/a/renards/" to """<meta name="description" content="Deux renardeaux.">""" +
            """<a href="/enfants/a/renards/saison-2/">2</a><a href="/enfants/a/renards/saison-1/">1</a>""",
        "https://tv/enfants/b/zou/" to "<p>No seasons</p>",
        "https://tv/enfants/b/voyage/1-voyage.html" to """<script>{\"options\":{\"id\":\"11111111-2222-3333-4444-555555555555\"}}</script>""",
    )

    private fun episodes(vararg numbers: Int, id: String) =
        """{"result":[${numbers.withIndex().joinToString(",") { (i, n) -> """{"episode":$n,"title":"Épisode $n","content_has_medias":[{"media":{"si_id":"$id-${i + 1}"}}]}""" }}],"cursor":{"next":null}}"""

    private val okoo = Okoo(hosts) { url ->
        asked.add(url)
        pages[url] ?: when {
            url.startsWith("https://yatta/enfants_a_renards_saison-1/") -> episodes(1, 2, 3, id = "r1")
            url.startsWith("https://yatta/enfants_a_renards_saison-2/") -> episodes(1, id = "r2")
            url.startsWith("https://yatta/enfants_b_zou/") -> episodes(0, 0, id = "z")
            url.startsWith("https://player/r1-3?") -> throw IOException("HTTP 422") // gone
            url.startsWith("https://player/") -> """{"video":{"url":"https://hls/master.m3u8"}}"""
            else -> throw IOException("HTTP 404 for $url")
        }
    }

    @Test
    fun `lists have the programmes or the films, by age`() {
        val series = okoo.titles(Category.CHILDREN_SERIES, null, Order.NEWEST, 1)
        assertEquals(listOf("ok:p:enfants/a/renards", "ok:p:enfants/b/zou"), series.titles.map { it.id })
        assertEquals("Zou & moi", series.titles[1].name)
        assertEquals("https://medias.france.tv/a/400x0/p.jpg", series.titles[0].poster)
        assertFalse(series.hasMore)
        // The episodes of other shelves stay in their programmes, and the podcasts are left out
        assertEquals(listOf("ok:f:enfants/b/voyage/1-voyage.html"), okoo.titles(Category.CHILDREN_FILMS, null, Order.NEWEST, 1).titles.map { it.id })
        assertEquals(listOf("Les Petits Renards"), okoo.titles(Category.CHILDREN_SERIES, KidsAge.AGE_3_5, Order.NEWEST, 1).titles.map { it.name })
        assertEquals(listOf("Zou & moi"), okoo.search("ZOU", 1).titles.map { it.name })
        assertTrue(okoo.titles(Category.CHILDREN_SERIES, null, Order.NEWEST, 2).titles.isEmpty())
    }

    @Test
    fun `a programme has its seasons, and each only the episodes that play`() {
        val whole = okoo.titles(Category.CHILDREN_SERIES, null, Order.NEWEST, 1).titles.first()
        assertTrue(whole.isWhole && whole.isOkoo)
        val (first, second) = okoo.seasons(whole)
        assertEquals("ok:s:enfants/a/renards/saison-1", first.id)
        assertEquals("Les Petits Renards - Saison 2", second.name)
        assertEquals(whole.id, first.seriesKey)
        assertEquals(second, okoo.seasonAfter(first))
        assertNull(okoo.seasonAfter(second))
        val episodes = okoo.episodes(first.id).getValue(Version.VF)
        assertEquals(listOf(1, 2), episodes.map { it.number })
        assertEquals(mapOf(Provider.OKOO to "r1-2"), episodes[1].embeds)
        assertTrue(okoo.embedPage("r1-2").startsWith("https://player/r1-2?country_code=FR&device_type=mobile&os=ios"))
        // Kept for a while: playing an episode does not ask again
        val before = asked.size
        okoo.episodes(first.id)
        assertEquals(before, asked.size)
        // Without seasons, the programme is its only one; without numbers, they go in order
        val zou = okoo.seasons(Title("ok:p:enfants/b/zou", "Zou & moi", null, isSeries = true)).single()
        assertEquals("ok:s:enfants/b/zou", zou.id)
        assertEquals(listOf(1, 2), okoo.episodes(zou.id).getValue(Version.VF).map { it.number })
        assertEquals("Deux renardeaux.", okoo.details(first.id).description)
    }

    @Test
    fun `a film is one episode with the video of its page`() {
        val embeds = okoo.episodes("ok:f:enfants/b/voyage/1-voyage.html").getValue(Version.VF).single().embeds
        assertEquals(mapOf(Provider.OKOO to "11111111-2222-3333-4444-555555555555"), embeds)
    }

    @Test
    fun `the player API gives the signed address, and nothing for DRM`() {
        val http = Http { url, _, _ ->
            when {
                url == "https://player/a" -> """{"video":{"url":"https://hls/m.m3u8","token":{"akamai":"https://sign/?f=json"}}}"""
                url.startsWith("https://sign/?f=json&url=https%3A%2F%2Fhls%2Fm.m3u8") -> """{"url":"https://hls/m.m3u8?hdnea=1"}"""
                url == "https://player/drm" -> """{"video":{"url":"https://hls/x.mpd","drm":true}}"""
                else -> """{"message":"Vidéo indisponible"}"""
            }
        }
        assertEquals("https://hls/m.m3u8?hdnea=1", okooStream("https://player/a", http)?.url)
        assertNull(okooStream("https://player/drm", http))
        assertNull(okooStream("https://player/gone", http))
    }
}
