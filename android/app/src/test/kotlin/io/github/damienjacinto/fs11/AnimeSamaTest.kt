package io.github.damienjacinto.fs11

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimeSamaTest {
    /** Anime-Sama with these pages, by their paths. */
    private fun site(vararg pages: Pair<String, String>) = AnimeSama { url, _, _ ->
        val path = url.removePrefix(AnimeSama.ORIGIN)
        pages.toMap()[path] ?: throw IOException("HTTP 404 for $path")
    }

    private fun card(name: String, title: String) =
        """<div class="as-carte as-carte-oeuvre" data-url="/catalogue/$name/" data-cat="oeuvre" data-nom="$title" data-img="https://img/$name.jpg">"""

    @Test
    fun `the lists have whole anime, with more while a later page is linked`() {
        val html = card("frieren", "Frieren") + card("parry", "I Will &quot;Parry&quot;  All") + card("frieren", "Again") +
            """<a href="?type%5B0%5D=Anime&amp;page=2">2</a>"""
        val list = "catalogue/?type%5B%5D=Anime&tri=ajout"
        val site = site(list to html, "$list&page=2" to html)
        val first = site.titles(Category.ANIME_SAMA, null, Order.NEWEST, 1)
        assertEquals(
            listOf(
                Title("as:frieren", "Frieren", "https://img/frieren.jpg", true),
                Title("as:parry", "I Will \"Parry\" All", "https://img/parry.jpg", true),
            ),
            first.titles,
        )
        assertTrue(first.hasMore)
        assertFalse(site.titles(Category.ANIME_SAMA, null, Order.NEWEST, 2).hasMore)
    }

    @Test
    fun `the lists are sorted and limited to a genre`() {
        val asked = mutableListOf<String>()
        val site = AnimeSama { url, _, _ -> "".also { asked += url.substringAfter("Anime") } }
        site.titles(Category.ANIME_SAMA, Genre.MARTIAL_ARTS, Order.TOP_RATED, 1)
        site.titles(Category.ANIME_SAMA, null, Order.NEWEST, 3)
        site.search("one piece", 1)
        assertEquals(
            listOf("&tri=note&genre%5B%5D=Arts+martiaux", "&tri=ajout&page=3", "&search=one+piece"),
            asked,
        )
    }

    private val show = """<div class="oe-affiche"> <img src="https://img/poster.jpg"></div><h1 id="titreOeuvre">Show</h1>
        <input accept="image/*">
        /* Cartes des saisons :
           panneauAnime("nom", "saison1/vostfr"); */
        function panneauAnime(nom, url) { oePanneau(nom, url, false); }
        /*panneauAnime("nom", "url"); -> on en met autant qu'on veut à la ligne*/
        panneauAnime("Saga 1 [Episode 1 à 61]", "saison1/vostfr");
        panneauAnime("Saga 1 - Partie 2", "saison1-2/vostfr");
        panneauAnime("Film", "film/vostfr");
        panneauAnime("Saison 2", "saison2/vostfr");
        panneauAnime("Hors série", "saison1hs/vostfr");
        //panneauAnime("Saison 3", "saison3/vostfr");
        <!--panneauAnime("Saison 4", "saison4/vostfr");-->
        /*panneauAnime("Saison 5", "saison5/vostfr");
        panneauAnime("Saison 6", "saison6/vostfr");
        panneauAnime("OAV", "oav/vostfr");*/"""

    @Test
    fun `the seasons are those shown, not those of the model in comments`() {
        val seasons = site("catalogue/show/" to show).seasons(Title("as:show/saison2", "Show - Saison 2", null, true))
        assertEquals(listOf("saison1", "saison1-2", "film", "saison2", "saison1hs"), seasons.map { it.id.removePrefix("as:show/") })
        assertEquals(Title("as:show/saison1", "Show - Saga 1", "https://img/poster.jpg", true, "Saga 1"), seasons.first())
        assertEquals(listOf(1, 1, null, 2, null), seasons.map { it.season })
        assertEquals(setOf("as:show"), seasons.map { it.seriesKey }.toSet())
        assertEquals("Show", seasons.first().seriesName)
        assertEquals(emptyList<Title>(), site("catalogue/show/" to "<h1>Show</h1>").seasons(Title("as:show", "Show", null, true)))
    }

    private fun episodes(token: String = "1.2.abc", languages: String = """["vostfr"]""", labels: String = "") = """
        <script>var eps1 = ["lien:11","lien:21","lien:31"];
        var eps2 = ["lien:12","https://www.uqload.vc/embed-1.html"];</script>
        <script>var epsMeta = {"11":["a.uqload.vc"],"12":["ansembed.net"],"21":["ansembed.net",1],"31":["sibnet.ru"]};
        var epsJeton = "$token"; var languesDispo = $languages;
        var lecteursInfos = {"ansembed.net":{"nom":"Vidmoly"},"uqload.vc":{"nom":"Uqload"},"sibnet.ru":{"nom":"Vidmoly","mort":true}};</script>
        $labels"""

    private fun link(token: String, number: Int) = "${AnimeSama.ORIGIN}api/lien.php?j=$token&l=$number"

    @Test
    fun `an episode has the players that work, in the order to try them`() {
        val site = site(
            "catalogue/show/saison1/vostfr/" to episodes(languages = """["vostfr","vf","va"]"""),
            "catalogue/show/saison1/vf/" to episodes(token = "4"),
        )
        val found = site.episodes("as:show/saison1")
        assertEquals(listOf(Version.VF, Version.VOSTFR), found.keys.toList())
        val first = found.getValue(Version.VOSTFR).first()
        assertEquals(listOf(Provider.VIDMOLY to link("1.2.abc", 12), Provider.UQLOAD to link("1.2.abc", 11)), first.embeds.toList())
        // Neither the third one, on a player that is gone, nor the deleted video of the second one
        assertEquals(
            listOf(mapOf(Provider.VIDMOLY to link("4", 12), Provider.UQLOAD to link("4", 11)), mapOf(Provider.UQLOAD to "https://www.uqload.vc/embed-1.html")),
            found.getValue(Version.VF).map { it.embeds },
        )
        assertEquals(emptyMap<Version, List<Episode>>(), site.episodes("as:show"))
        assertEquals(setOf(Version.VF), site("catalogue/show/film/vf/" to episodes()).episodes("as:show/film").keys)
        assertThrows(IOException::class.java) { site.episodes("as:other/saison1") }
    }

    @Test
    fun `an episode is called as on the site`() {
        fun labels(calls: String) =
            site("catalogue/show/saison1/vostfr/" to episodes(labels = calls)).episodes("as:show/saison1").getValue(Version.VOSTFR).map { it.label }
        assertEquals(listOf(null, null), labels(""))
        assertEquals(listOf(null, null), labels("creerListe(1, 3);"))
        assertEquals(listOf("62", "63"), labels("resetListe();\ncreerListe(62, 64);"))
        assertEquals(listOf("OAV", "1"), labels("newSP(\"OAV\"); finirListe(1);"))
        assertEquals(listOf(null, null), labels("/*\ncreerListe(62, 64);\n*/"))
    }

    @Test
    fun `after a season comes its next part, then the next season`() {
        val site = site(
            "catalogue/show/" to show,
            "catalogue/show/saison1/vostfr/" to episodes(),
            "catalogue/show/saison1-2/vostfr/" to episodes(),
        )
        val (first, second, film, last) = site.seasons(Title("as:show", "Show", null, true))
        fun next(season: Title, episode: Int) = site.next(season, Version.VOSTFR, episode)?.let { (after, found) -> after.id to found.number }
        assertEquals("as:show/saison1" to 2, next(first, 1))
        assertEquals("as:show/saison1-2" to 1, next(first, 2))
        assertEquals(last, site.seasonAfter(second))
        assertNull(site.seasonAfter(film))
        assertNull(site.seasonAfter(last))
    }

    @Test
    fun `the site gives the address of a player`() {
        val path = "api/lien.php?j=1&l=2"
        assertEquals("https://ansembed.net/e/1", site(path to """{"u":"https:\/\/ansembed.net\/e\/1"}""").embedPage(AnimeSama.ORIGIN + path))
        assertThrows(IOException::class.java) { site(path to """{"erreur":"expire"}""").embedPage(AnimeSama.ORIGIN + path) }
        assertThrows(IOException::class.java) { site(path to "<html>").embedPage(AnimeSama.ORIGIN + path) }
        assertEquals("https://uqload.vc/1", site().embedPage("https://uqload.vc/1"))
    }

    @Test
    fun `the details are on the page of the anime`() {
        val html = """<p class="oe-meta">2023<span>·</span></p><div class="oe-genres"><a>Aventure</a> <a>Drame</a></div>
            <p id="synopsisText" class="x">L&#039;elfe<br>
            Frieren</p>"""
        val details = site("catalogue/show/" to html).details("as:show/saison1")
        assertEquals(listOf("L'elfe Frieren", "2023", "Aventure, Drame"), listOf(details.description, details.year, details.genres))
    }

    @Test
    fun `a season is kept with its name`() {
        val season = Title("as:show/kai", "Show - Kai - Saga 1", null, true, "Kai - Saga 1")
        assertEquals(listOf(season), readTitles(writeTitles(listOf(season))))
        val watched = listOf(Watched(season, 5, Version.VF, 1, "62"))
        assertEquals(watched, readWatched(writeWatched(watched)))
    }

    @Test
    fun `Vidmoly has its video in its page`() {
        val page = """player.setup({ sources: [{ file: 'https://host/hls/a.m3u8?t=1&s=2' }], image: "x" })"""
        assertEquals("https://host/hls/a.m3u8?t=1&s=2", Provider.VIDMOLY.findPlaylist(page))
        assertNull(Provider.VIDMOLY.findPlaylist("<html>"))
    }

    @Test
    fun `at least one source of anime is on`() {
        val both = listOf(Category.ANIME, Category.ANIME_SAMA)
        assertEquals(both, sourcesWithout(listOf("")))
        assertEquals(listOf(Category.ANIME_SAMA), sourcesWithout(listOf("ANIME")))
        assertEquals(both, sourcesWithout(listOf("ANIME", "ANIME_SAMA")))
    }
}
