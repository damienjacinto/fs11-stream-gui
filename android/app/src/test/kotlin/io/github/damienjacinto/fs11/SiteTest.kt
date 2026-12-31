package io.github.damienjacinto.fs11

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SiteTest {
    private fun embeds(answer: String) = Site("example.org", { url, referer, _ ->
        assertEquals("https://example.org/engine/ajax/film_api.php?id=42", url)
        assertEquals("https://example.org/", referer)
        answer
    }).filmEmbeds("42")

    private fun page(html: String, category: Category = Category.FILMS, page: Int = 1, expectedUrl: String? = null) =
        Site("example.org", { url, _, _ ->
            if (expectedUrl != null) assertEquals(expectedUrl, url)
            html
        }).titles(category, null, Order.NEWEST, page)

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
        page("", Category.SERIES, 1, "https://example.org/index.php?do=cat&category=s-tv")
        page("", Category.SERIES, 2, "https://example.org/index.php?cstart=2&do=cat&category=s-tv")
    }

    @Test
    fun `a genre or a country has its own list`() {
        val requests = mutableListOf<String>()
        val site = Site("example.org", { url, _, form ->
            requests += url.removePrefix("https://example.org/index.php?") + form?.get("set_new_sort")?.let { " $it" }.orEmpty()
            ""
        })
        site.titles(Category.FILMS, Genre.ACTION, Order.NEWEST, 1)
        site.titles(Category.SERIES, Genre.ACTION, Order.MOST_WATCHED, 2)
        site.titles(Category.FILMS, Genre.LIVE_SHOWS, Order.MOST_WATCHED, 2)
        site.titles(Category.FILMS, Country.KOREAN, Order.TOP_RATED, 3)
        site.titles(Category.ANIME, null, Order.TOP_RATED, 1)
        site.titles(Category.ANIME, Genre.MYSTERY, Order.NEWEST, 2)
        site.titles(Category.ANIME, Genre.SLICE_OF_LIFE, Order.TOP_RATED, 1)
        assertEquals(
            listOf(
                "do=cat&category=actions",
                "cstart=2&do=cat&category=action-serie- dle_sort_cat",
                "cstart=2&do=xfsearch&xfname=genre-1&xf=spectacle dle_sort_xfsearch",
                "cstart=3&do=xfsearch&xfname=lang&xf=Cor%C3%A9en dle_sort_xfsearch",
                "do=cat&category=manga-streaming-1 dle_sort_cat",
                "cstart=2&do=xfsearch&xfname=manga_genre&xf=Myst%C3%A8re",
                "do=xfsearch&xfname=tagz&xf=slice+of+life dle_sort_xfsearch",
            ),
            requests,
        )
    }

    @Test
    fun `the anime are not sorted by how watched they are`() {
        assertEquals(listOf(Order.NEWEST, Order.TOP_RATED, Order.MOST_WATCHED), Order.of(isAnime = false))
        assertEquals(listOf(Order.NEWEST, Order.TOP_RATED), Order.of(isAnime = true))
    }

    @Test
    fun `every page is asked for in the order chosen`() {
        val forms = mutableListOf<Map<String, String>?>()
        val site = Site("example.org", { _, _, form -> "".also { forms += form } })
        site.titles(Category.FILMS, null, Order.NEWEST, 1)
        site.titles(Category.FILMS, null, Order.MOST_WATCHED, 2)
        val sort = mapOf(
            "dlenewssortby" to "news_read", "dledirection" to "desc",
            "set_new_sort" to "dle_sort_cat", "set_direction_sort" to "dle_direction_cat",
        )
        assertEquals(listOf(null, sort), forms) // newest first is the site's own order
    }

    @Test
    fun `known players are kept in order`() {
        val answer = """{"players":{"dood":{"default":"https://d/1"},"uqload":{"default":"https://u/1"},
            "luluvid":{"default":"https://l/1"},"filmoon":{"default":"https://f/1"},"voe":{"default":"https://o/1"},
            "vidzy":{"default":"https://v/1","vostfr":"https://v/2"}}}"""
        val players = listOf(
            Provider.VIDZY to "https://v/1", Provider.UQLOAD to "https://u/1", Provider.VOE to "https://o/1", Provider.FILEMOON to "https://f/1",
        )
        assertEquals(players, embeds(answer).toList())
    }

    @Test
    fun `missing players are left out`() {
        assertEquals(emptyMap<Provider, String>(), embeds("""{"players":[]}"""))
        assertEquals(emptyMap<Provider, String>(), embeds("""{"players":{"vidzy":{"default":""},"uqload":[]}}"""))
    }

    /** A site that gives these answers to these paths. */
    private fun site(vararg answers: Pair<String, String>, isAnime: Boolean = false) = Site("example.org", { url, _, form ->
        val request = url.removePrefix("https://example.org/") + form?.let { " $it" }.orEmpty()
        answers.toMap()[request] ?: throw IOException("Unexpected request: $request")
    }, isAnime)

    @Test
    fun `episodes are sorted and only kept if they can be played`() {
        val answer = """{"vf":{"10":{"vidzy":"https://v/10"},"2":{"premium":"https://p/2","uqload":"https://u/2"},
            "3":{"premium":"https://o/3"},"4":{"voe":"https://o/4","netu":"https://f/4"},"x":{"vidzy":"https://v/x"}},"vostfr":[],"vo":{"1":{"vidzy":"https://v/1"}},
            "info":{"2":{"title":"Épisode 2"},"10":{"title":"L&#039;Épisode 10 "}}}"""
        assertEquals(
            mapOf(
                Version.VF to listOf(
                    Episode(2, "", mapOf(Provider.UQLOAD to "https://u/2")),
                    Episode(4, "", mapOf(Provider.VOE to "https://o/4", Provider.FILEMOON to "https://f/4")),
                    Episode(10, "L'Épisode 10", mapOf(Provider.VIDZY to "https://v/10")),
                ),
            ),
            site("ep-data.php?id=42" to answer).episodes("42"),
        )
    }

    @Test
    fun `seasons are sorted with the current one`() {
        val current = Title("42", "Show - Saison 2", "https://p/2", true)
        val film = "engine/ajax/film_api.php?id=42"
        val others = """[{"id":9,"title":"Show - Hors série","affiche":""},{"id":10,"title":"Show - Saison 10","affiche":"https://p/10"},
            {"id":1,"title":"Show - Saison 1","affiche":"/1.jpg"},{"id":42,"title":"Again"},{"id":"x","title":"Bad"}]"""
        val site = site(
            film to """{"players":[],"meta":{"tagz":"s-7"}}""",
            "engine/ajax/get_seasons.php?serie_tag=s-7&news_id=42" to others,
        )
        assertEquals(
            listOf(
                Title("1", "Show - Saison 1", "https://example.org/1.jpg", true),
                current,
                Title("10", "Show - Saison 10", "https://p/10", true),
                Title("9", "Show - Hors série", "https://p/2", true),
            ),
            site.seasons(current),
        )
        for (meta in listOf("[]", """{"tagz":""}""", """{"tagz":"s-1&x=2"}""")) {
            assertEquals(listOf(current), site(film to """{"players":[],"meta":$meta}""").seasons(current))
        }
    }

    @Test
    fun `an episode is followed by the next one or by the next season`() {
        fun episodes(vararg numbers: Int) = numbers.joinToString(",", "{", "}") { """"$it":{"vidzy":"https://v/$it"}""" }
        val first = Title("1", "Show - Saison 1", null, true)
        val second = Title("2", "Show - Saison 2", null, true)
        val last = Title("4", "Show - Saison 4", null, true)
        val seasons = """[{"id":1,"title":"Show - Saison 1"},{"id":2,"title":"Show - Saison 2"},{"id":4,"title":"Show - Saison 4"}]"""
        val site = site(
            "ep-data.php?id=1" to """{"vf":${episodes(1, 2, 4)},"vostfr":${episodes(1, 2, 3, 4, 5)}}""",
            "ep-data.php?id=2" to """{"vostfr":${episodes(1, 2)}}""",
            "ep-data.php?id=4" to """{"vostfr":${episodes(1)}}""",
            *listOf(1, 2, 4).flatMap {
                listOf(
                    "engine/ajax/film_api.php?id=$it" to """{"meta":{"tagz":"s-7"}}""",
                    "engine/ajax/get_seasons.php?serie_tag=s-7&news_id=$it" to seasons,
                )
            }.toTypedArray(),
        )
        assertEquals(first to 2, site.next(first, Version.VF, 1)?.let { (season, episode) -> season to episode.number })
        assertEquals("a missing episode", null, site.next(first, Version.VF, 2))
        assertEquals("the end of the season in the other version", null, site.next(first, Version.VF, 4))
        assertEquals(second to 1, site.next(first, Version.VOSTFR, 5)?.let { (season, episode) -> season to episode.number })
        assertEquals("a missing season", null, site.next(second, Version.VOSTFR, 2))
        assertEquals("the last season", null, site.next(last, Version.VOSTFR, 1))
        assertEquals("a season without the version", null, site.next(first, Version.VF, 5))
        assertEquals("no season number", null, site.next(Title("4", "Show", null, true), Version.VOSTFR, 1))
    }

    @Test
    fun `search gives films and each season of series`() {
        val html = """
            <div class='search-item search-series' data-seasons='[{&quot;n&quot;:1,&quot;l&quot;:&quot;\/11-show-saison-1.html&quot;,&quot;p&quot;:&quot;https:\/\/p\/1&quot;},{&quot;n&quot;:2,&quot;l&quot;:&quot;\/12-show.html&quot;}]'>
              <img src='https://p/show'><div class='search-title'>Show - Série</div></div>
            <div class='search-item' onclick="location.href='/21-film.html'"><img src='https://p/film'><div class='search-title'>L&#039;Film</div></div>
            <div class='search-item' onclick="location.href='/22-x.html'"><div class='search-title'>Other - Saison 3</div></div>
            <div class='search-item' onclick="location.href='https://elsewhere/'"><div class='search-title'>Ad</div></div>
            <div class='search-item search-more'>More</div>"""
        val request = "engine/ajax/search.php {query=a & b, page=2}"
        assertEquals(
            TitlePage(
                listOf(
                    Title("11", "Show - Saison 1", "https://p/1", true),
                    Title("12", "Show - Saison 2", "https://p/show", true),
                    Title("21", "L'Film", "https://p/film", false),
                    Title("22", "Other - Saison 3", null, true),
                ),
                hasMore = true,
            ),
            site(request to html).search("a & b", 2),
        )
        val nothing = "<div class='search-item'>Aucun résultat</div>"
        assertEquals(TitlePage(emptyList(), false), site(request to nothing).search("a & b", 2))
    }

    @Test
    fun `details are read from the pages of films and series`() {
        val film = """<h1>A <span class="release_date"> - <a>2026</a></span></h1>
            <div class="facts"><span class="certification">-16</span> - <span class="genres"><a>Crime</a>, <a>Action</a></span>
            <span class="runtime">- 1h30</span></div>
            <div class="fdesc"><p class="desc-text">Advertisement</p> L&#039;histoire.  Fin. </div>
            <ul class="flist"><li><span>Titre Original:</span> A</li><li><span>Réalisateur:</span> <a>R</a></li>
            <li><span>Acteurs:</span> <a>B</a>, <a>C</a></li></ul>"""
        assertEquals(
            Details("L'histoire. Fin.", "2026", "1h30", "16", "Crime, Action", "R", "B, C"),
            site("index.php?newsid=42" to film).details("42"),
        )
        val series = """<div class="facts"><span class="certification">-Non classé</span> - <span class="release">2024 -</span>
            <span class="genres">Drame</span> - <span class="runtime"></span></div>
            <div class="flist"><div class="fdesc"><p>Texte.</p></div></div>
            <div class="flist"><ul><li><span>Avec :</span> <a>B</a></li></ul></div>"""
        assertEquals(
            Details("Texte.", "2024", "", "", "Drame", "", "B"),
            site("index.php?newsid=42" to series).details("42"),
        )
        assertThrows(IOException::class.java) { site("index.php?newsid=42" to "Just a moment").details("42") }
    }

    @Test
    fun `an answer that is not JSON is an error`() {
        assertThrows(IOException::class.java) { embeds("<html>Just a moment</html>") }
    }

    private fun results(vararg names: Pair<Int, String>) = names.joinToString("") { (id, name) ->
        "<div class='search-item' onclick=\"location.href='/$id-x.html'\"><div class='search-title'>$name</div></div>"
    }

    @Test
    fun `anime have their own episodes, and names without the year`() {
        val answer = """{"vf":{},"vostfr":{"1":{"vidzy":"https://v/1","luluvid":"https://l/1"},"2":{"vidzy":"","luluvid":"https://l/2"}},
            "info":{"1":{"title":"Le complot"}}}"""
        assertEquals(
            mapOf(
                Version.VOSTFR to listOf(
                    Episode(1, "Le complot", mapOf(Provider.VIDZY to "https://v/1", Provider.LULUVID to "https://l/1")),
                    Episode(2, "", mapOf(Provider.LULUVID to "https://l/2")),
                ),
            ),
            site("engine/ajax/manga_episodes_api.php?id=42" to answer, isAnime = true).episodes("42"),
        )
        assertEquals(
            listOf(Title("1", "Tsubasa (2018) - Saison 1", null, true), Title("2", "Film", null, true)),
            site("engine/ajax/search.php {query=a, page=1}" to results(1 to "Tsubasa (2018) - Saison 1 (2018)", 2 to "Film (2025)"), isAnime = true)
                .search("a", 1).titles,
        )
    }

    @Test
    fun `seasons of anime are found by name`() {
        val first = Title("1", "Show - Saison 1", null, true)
        val search = "engine/ajax/search.php {query=Show - Saison, page=1}"
        val few = results(5 to "Show:Re - Saison 1", 4 to "Show - Saison 2 - Final Part (2023)", 2 to "Show - Saison 2 (2022)", 1 to "Show - Saison 1")
        assertEquals(
            listOf(first, Title("2", "Show - Saison 2", null, true), Title("4", "Show - Saison 2 - Final Part", null, true)),
            site(search to few, isAnime = true).seasons(first),
        )
        // As many as the search can give: there may be more
        val many = results(*(1..20).map { it to "Show - Saison $it : Name" }.toTypedArray())
        val others = """[{"id":"1","season_number":1,"full_url":"a/1-show-saison-1-1999.html"},{"id":"21","season_number":21,"full_url":"a/21-show-saison-21-1999.html"},
            {"id":"30","season_number":1,"full_url":"a/30-showre-saison-1-1999.html"},{"id":"31","season_number":999,"full_url":"a/31-show-saison-1-1999.html"}]"""
        val found = site(search to many, "engine/ajax/get_seasons.php?serie_tag=&news_id=0&title_base=Show" to others, isAnime = true).seasons(first)
        assertEquals((1..21).toList(), found.map { it.season })
        assertEquals(Title("21", "Show - Saison 21", null, true), found.last())
        val film = Title("9", "Film", null, true)
        assertEquals(listOf(film), site(isAnime = true).seasons(film))
    }
}
