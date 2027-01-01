package io.github.damienjacinto.fs11

import android.util.Log
import java.io.IOException
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

/**
 * A film, or one season of a series. The lists of [AnimeSama] have whole anime,
 * and [part] is what it calls each season, at the end of the name. Those of
 * [Okoo] have whole programmes.
 */
data class Title(val id: String, val name: String, val poster: String?, val isSeries: Boolean, val part: String? = null) {
    val isAnimeSama: Boolean get() = id.startsWith(ANIME_SAMA_ID)
    val isWholeAnime: Boolean get() = isAnimeSama && '/' !in id
    val isOkoo: Boolean get() = id.startsWith(OKOO_ID)

    /** A whole anime or programme, rather than one of its seasons. */
    val isWhole: Boolean get() = isWholeAnime || id.startsWith("${OKOO_ID}p:")

    /** The number of the season, if the name has one or, on Anime-Sama, its address. */
    val season: Int? get() = (if (isAnimeSama) SEASON_PATH.find(id) else SEASON.find(name))?.groupValues?.get(1)?.toIntOrNull()

    /** The same for all the seasons of a series, which the site only links by their names. */
    val seriesKey: String
        get() = when {
            isAnimeSama -> id.substringBefore('/')
            isOkoo -> okooWholeId(id)
            else -> seriesName?.lowercase() ?: id
        }

    /** Without the season, or null if the name has none. */
    val seriesName: String?
        get() {
            if (part != null) return name.removeSuffix(" - $part")
            val start = SEASON.find(name)?.range?.first?.takeIf { isSeries } ?: return null
            return name.take(start).trimEnd(' ', '-', '–', '/', ':').ifEmpty { null }
        }
}

internal const val ANIME_SAMA_ID = "as:"
private val SEASON_PATH = Regex("""/saison(\d+)(?:-\d+)?$""")
internal val SEASON = Regex("""\bsaison\s+(\d+)""", RegexOption.IGNORE_CASE)

/** One page of a list, and whether another one follows. */
data class TitlePage(val titles: List<Title>, val hasMore: Boolean)

/**
 * An episode in one version. [name] is empty if it only has a number, and [label]
 * is what the site calls it when it is not its number in the season.
 */
data class Episode(val number: Int, val name: String, val embeds: Map<Provider, String>, val label: String? = null)

/** What the page of a title says about it, in French. What it does not say is empty. */
data class Details(
    val description: String,
    val year: String,
    val length: String,
    val minimumAge: String,
    val genres: String,
    val director: String,
    val cast: String,
)

/** The site also has "vo", left out because its Vidzy videos time out. */
enum class Version(val id: String, val label: String) {
    VF("vf", "VF"),
    VOSTFR("vostfr", "VOSTFR"),
}

/** The lists of the sites. [slug] names them in the address of their pages. */
enum class Category(val slug: String, val isSeries: Boolean, val side: Side = Side.STREAM) {
    FILMS("films", false),
    SERIES("s-tv", true),

    /** By season. The few films among them are the same for the site, with one episode. */
    ANIME("manga-streaming-1", true, Side.ANIME),

    /** The other source of anime. */
    ANIME_SAMA("", true, Side.ANIME),

    CHILDREN_FILMS("", false, Side.CHILDREN),
    CHILDREN_SERIES("", true, Side.CHILDREN),
    ;

    val isAnime get() = side == Side.ANIME
}

/** What a list can be limited to. The site only takes one at a time. */
sealed interface Filter

/**
 * The genres of the sites' menus, with the names of their lists; null if there is
 * none. For the anime, it is the longest of the lists of a genre and of a tag, as
 * "field/value". Anime-Sama has names for them.
 */
enum class Genre(
    private val films: String?,
    private val series: String?,
    private val anime: String? = null,
    private val animeSama: String? = null,
) : Filter {
    ACTION("actions", "action-serie-", "manga_genre/Action", "Action"),
    ADVENTURE("aventures", "aventure-series-", "tagz/adventure", "Aventure"),
    ANIMATION("animations", "animation-serie-"),
    BIOPIC("biopics", "serie-biopic-"),
    COMEDY("comedies", "comedie-serie-", "manga_genre/Comédie", "Comédie"),
    CRIME("policiers", "policier-series-", "manga_genre/Crime", "Crime"),
    DOCUMENTARY("documentaires", "documentaire-serie-"),
    DRAMA("drames", "drame-serie-", "manga_genre/Drame", "Drame"),
    FAMILY("familles", "familles-series-"),
    FANTASY("fantastiques", "fantastique-series-", "tagz/fantasy", "Fantasy"),
    HISTORICAL("historiques", "serie-historiques-", "tagz/historical", "Historique"),
    HORROR("epouvante-horreurs", "horreur-serie-", "tagz/horror", "Horreur"),
    ISEKAI(null, null, "tagz/isekai", "Isekai"),
    K_DRAMA(null, "k-drama-"),
    LEGAL(null, "judiciare-series-"),
    LIVE_SHOWS("spectacle", null),
    MAGIC(null, null, "tagz/magic", "Magie"),
    MARTIAL_ARTS("art-martiaux", null, "tagz/martial arts", "Arts martiaux"),
    MECHA(null, null, "tagz/mecha", "Mechas"),
    MEDICAL(null, "medical-series-"),
    MUSIC(null, null, "tagz/music", "Musique"),
    MYSTERY(null, null, "manga_genre/Mystère", "Mystère"),
    PSYCHOLOGICAL(null, null, "tagz/psychological", "Psychologique"),
    REALITY_TV(null, "streaming-tv-realits"),
    ROMANCE("romances", "romance-series-", "tagz/romance", "Romance"),
    SCHOOL(null, null, "tagz/school", "Ecole"),
    SCIENCE_FICTION("science-fictions", "science-fiction-series-", "manga_genre/Science-Fiction", "Science-fiction"),
    SEINEN(null, null, "tagz/seinen", "Seinen"),
    SHOUJO(null, null, "tagz/shoujo", "Shôjo"),
    SHOUNEN(null, null, "tagz/shounen", "Shônen"),
    SLICE_OF_LIFE(null, null, "tagz/slice of life", "Slice of Life"),
    SPORTS(null, null, "tagz/sports", "Sport"),
    SPY("espionnages", null),
    SUPERNATURAL(null, null, "tagz/supernatural", "Surnaturel"),
    THRILLER("thrillers", "thriller-series-", "manga_genre/Thriller", "Thriller"),
    WAR("guerres", null, "tagz/war", "Guerre"),
    WESTERN("westerns", "western-series-"),
    ;

    fun slug(category: Category): String? = when (category) {
        Category.FILMS -> films
        Category.SERIES -> series
        Category.ANIME -> anime
        Category.ANIME_SAMA -> animeSama
        Category.CHILDREN_FILMS, Category.CHILDREN_SERIES -> null // by age instead
    }
}

/** The countries of the site's menus, which are the original [language] of the films. Series have none. */
enum class Country(val language: String) : Filter {
    ENGLISH("Anglais"),
    FRENCH("Français"),
    SPANISH("Espagnol"),
    JAPANESE("Japonais"),
    GERMAN("Allemand"),
    ITALIAN("Italien"),
    KOREAN("Coréen"),
    CHINESE("Chinois"),
    RUSSIAN("Russe"),
    DUTCH("Néerlandais"),
    NORWEGIAN("Norvégien"),
    PORTUGUESE("Portugais"),
    DANISH("Danois"),
    POLISH("Polonais"),
    INDIAN("Hindi"),
    SWEDISH("Suédois"),
    THAI("Thaï"),
    TURKISH("Turc"),
    ARABIC("Arabe"),
}

/**
 * The orders of the site's lists, by the names it gives them. It also has
 * "comm_num", left out because it gives the same lists as [NEWEST].
 */
enum class Order(val field: String, val direction: String) {
    NEWEST("date", "desc"),
    TOP_RATED("rating", "desc"),
    MOST_WATCHED("news_read", "desc");

    companion object {
        /** Those of a side of the app: the anime are not sorted by how watched they are, and Okoo has its own order only. */
        fun of(side: Side) = when (side) {
            Side.STREAM -> entries
            Side.ANIME -> entries - MOST_WATCHED
            Side.CHILDREN -> listOf(NEWEST)
        }
    }
}

/** The pages and the API of one of the sites, on the given [domain]. */
class Site(private val domain: String, private val http: Http, private val isAnime: Boolean = false) : Catalog {
    override val origin get() = "https://$domain/"

    override fun titles(category: Category, filter: Filter?, order: Order, page: Int): TitlePage {
        val start = if (page > 1) "cstart=$page&" else ""
        val slug = (filter as? Genre)?.slug(category) ?: category.slug
        // The field and the value of the filters that are not categories for the site
        val field = when {
            filter is Country -> "lang" to filter.language
            category.isAnime && filter != null -> slug.substringBefore('/') to slug.substringAfter('/')
            filter == Genre.LIVE_SHOWS -> "genre-1" to slug
            else -> null
        }
        val kind = if (field == null) "cat" else "xfsearch"
        val list = field?.let { (name, value) -> "xfname=$name&xf=${URLEncoder.encode(value, "UTF-8")}" } ?: "category=$slug"
        // The site remembers the order for the session; without one, each page needs it
        val sort = mapOf(
            "dlenewssortby" to order.field,
            "dledirection" to order.direction,
            "set_new_sort" to "dle_sort_$kind",
            "set_direction_sort" to "dle_direction_$kind",
        )
        val html = http.request(
            "${origin}index.php?${start}do=$kind&$list", origin, sort.takeIf { order != Order.NEWEST },
        )
        val document = Jsoup.parse(html)
        val titles = document.select("a.short-poster[href]").mapNotNull { link ->
            val id = NEWS_ID.find(link.attr("href"))?.groupValues?.get(1) ?: return@mapNotNull null
            Title(id, clean(link.attr("alt")), posterUrl(link.selectFirst("img")?.attr("src")), category.isSeries)
        }
        val hasMore = document.select("a[href*=cstart=]").any { link ->
            (PAGE.find(link.attr("href"))?.groupValues?.get(1)?.toIntOrNull() ?: 0) > page
        }
        return TitlePage(titles.distinctBy { it.id }, hasMore && titles.isNotEmpty())
    }

    /** The details of a film or a season. */
    override fun details(id: String): Details {
        val page = Jsoup.parse(http.get("${origin}index.php?newsid=$id", origin))
        val facts = page.selectFirst(".facts") ?: throw IOException("No details on the page of $id")
        fun fact(name: String) = clean(facts.selectFirst(".$name")?.text().orEmpty()).trim('-', ' ')
        // Lines such as "Acteurs: A, B"; the labels differ between films and series
        fun people(vararg labels: String) = page.select(".flist li")
            .firstOrNull { line -> labels.any { line.selectFirst("span")?.text().orEmpty().startsWith(it) } }
            ?.select("a")?.joinToString(", ") { clean(it.text()) }.orEmpty()
        val description = page.selectFirst(".fdesc")
        description?.select(".desc-text")?.remove() // the same advertisement for every film
        return Details(
            description = clean(description?.text().orEmpty()),
            year = YEAR.find(facts.select(".release").text() + page.select(".release_date").text())?.value.orEmpty(),
            length = fact("runtime"),
            minimumAge = fact("certification").takeIf(NUMBER::matches).orEmpty(),
            genres = fact("genres"),
            director = people("Réalisateur", "Director"),
            cast = people("Acteurs", "Avec", "Casting"),
        )
    }

    /**
     * The embed page of a film on each player that has it. Empty if there is
     * none yet. Some players have the original version as another video, with
     * subtitles; the others have it as a sound track, or not at all.
     */
    fun filmEmbeds(id: String, audio: Audio = Audio.FRENCH): Map<Provider, String> {
        val players = json("engine/ajax/film_api.php?id=$id", ::JSONObject).optJSONObject("players")
        return embeds { player ->
            val versions = players?.optJSONObject(player)
            val original = versions?.optString(Version.VOSTFR.id).orEmpty().takeIf { audio == Audio.ORIGINAL }
            original?.ifEmpty { null } ?: versions?.optString("default")
        }
    }

    override fun episodes(id: String): Map<Version, List<Episode>> {
        val json = json(if (isAnime) "engine/ajax/manga_episodes_api.php?id=$id" else "ep-data.php?id=$id", ::JSONObject)
        val info = json.optJSONObject("info")
        return Version.entries.associateWith { version ->
            // PHP writes an empty object as [], which optJSONObject turns into null
            val episodes = json.optJSONObject(version.id) ?: JSONObject()
            episodes.keys().asSequence().mapNotNull { key ->
                val number = key.toIntOrNull() ?: return@mapNotNull null
                val players = episodes.optJSONObject(key)
                val embeds = embeds { players?.optString(it) }
                // Unnamed episodes come as "Épisode N"
                val name = clean(info?.optJSONObject(key)?.optString("title").orEmpty()).takeUnless(UNNAMED::matches)
                if (embeds.isEmpty()) null else Episode(number, name.orEmpty(), embeds)
            }.sortedBy { it.number }.toList()
        }.filterValues { it.isNotEmpty() }
    }

    /**
     * Every season of a series, [title] included, in order. The site has one
     * entry for each; they share a tag, found with the first request.
     */
    override fun seasons(title: Title): List<Title> {
        if (isAnime) return animeSeasons(title)
        val meta = json("engine/ajax/film_api.php?id=${title.id}", ::JSONObject).optJSONObject("meta")
        val tag = meta?.optString("tagz").orEmpty()
        if (!TAG_FORMAT.matches(tag)) return listOf(title)
        val others = json("engine/ajax/get_seasons.php?serie_tag=$tag&news_id=${title.id}", ::JSONArray)
        val seasons = (0 until others.length()).mapNotNull { index ->
            val season = others.optJSONObject(index) ?: return@mapNotNull null
            val id = season.optString("id").takeIf(NUMBER::matches) ?: return@mapNotNull null
            Title(id, clean(season.optString("title")), posterUrl(season.optString("affiche")) ?: title.poster, true)
        }
        return inOrder(listOf(title) + seasons)
    }

    /** Specials and the like have no number, and go last. A season can be in several parts, such as "Saison 4 - Final Part". */
    private fun inOrder(seasons: List<Title>) =
        seasons.distinctBy { it.id }.sortedWith(compareBy({ it.season ?: Int.MAX_VALUE }, { it.name.length }))

    /**
     * The anime have no tag, and are found by name: with the search or, as it only
     * gives 20 titles, with the list of seasons too. That one just has their
     * numbers, and mixes some series whose names start the same.
     */
    private fun animeSeasons(title: Title): List<Title> {
        val name = title.seriesName ?: return listOf(title)
        val results = search("$name - Saison", 1).titles
        val seasons = listOf(title) + results.filter { it.seriesKey == title.seriesKey }
        if (results.size < SEARCH_LIMIT) return inOrder(seasons)
        val query = "serie_tag=&news_id=0&title_base=${URLEncoder.encode(name, "UTF-8")}"
        val json = json("engine/ajax/get_seasons.php?$query", ::JSONArray)
        val others = (0 until json.length()).mapNotNull(json::optJSONObject)
        // The name in the address of the page
        fun nameOf(season: JSONObject) = SEASON_PAGE.find(season.optString("full_url"))?.groupValues?.get(1)
        val own = others.find { it.optString("id") == title.id }?.let(::nameOf) ?: return inOrder(seasons)
        return inOrder(
            seasons + others.mapNotNull { season ->
                val id = season.optString("id").takeIf(NUMBER::matches) ?: return@mapNotNull null
                val number = season.optInt("season_number", FILM_NUMBER)
                if (number == FILM_NUMBER || nameOf(season) != own) null
                else Title(id, "$name - Saison $number", title.poster, isSeries = true)
            },
        )
    }

    override fun seasonAfter(season: Title): Title? {
        val number = season.season ?: return null
        return seasons(season).find { it.season == number + 1 }
    }

    /** One page of search results; a series gives one title for each season. */
    override fun search(query: String, page: Int): TitlePage {
        val html = http.request(
            "${origin}engine/ajax/search.php", origin, mapOf("query" to query, "page" to page.toString()),
        )
        val titles = Jsoup.parse(html).select(".search-item").flatMap { item ->
            // Other rows say "no results" or "show more"
            val name = clean(item.selectFirst(".search-title")?.text() ?: return@flatMap emptyList())
            val poster = posterUrl(item.selectFirst("img")?.attr("src"))
            if (item.hasAttr("data-seasons")) searchSeasons(item, name, poster) else listOfNotNull(
                // Some seasons are listed on their own, like films
                pageId(ONCLICK.find(item.attr("onclick"))?.groupValues?.get(1))?.let { id ->
                    // The lists of anime do not have the year
                    if (isAnime) Title(id, name.replace(YEAR_SUFFIX, ""), poster, isSeries = true)
                    else Title(id, name, poster, isSeries = SERIES_NAME.containsMatchIn(name))
                },
            )
        }
        // The site ends a page with a "show more" row when another follows
        return TitlePage(titles.distinctBy { it.id }, "search-more" in html && titles.isNotEmpty())
    }

    private fun searchSeasons(item: Element, name: String, poster: String?): List<Title> {
        val seasons = try {
            JSONArray(item.attr("data-seasons"))
        } catch (e: JSONException) {
            Log.e(TAG, "Bad seasons for $name", e)
            return emptyList()
        }
        val series = name.replace(SERIES_SUFFIX, "")
        return (0 until seasons.length()).mapNotNull { index ->
            val season = seasons.optJSONObject(index) ?: return@mapNotNull null
            val id = pageId(season.optString("l")) ?: return@mapNotNull null
            Title(id, "$series - Saison ${season.optString("n")}", posterUrl(season.optString("p")) ?: poster, true)
        }
    }

    private fun <T> json(path: String, parse: (String) -> T): T {
        val text = http.get(origin + path, origin)
        return try {
            parse(text)
        } catch (e: JSONException) {
            throw IOException("Unexpected answer from the site", e)
        }
    }

    /** The embed page on each player, in the order to try them; [url] gives it by the player's name on the site. */
    private fun embeds(url: (String) -> String?): Map<Provider, String> = buildMap {
        for (provider in Provider.of(isAnime)) {
            provider.ids.firstNotNullOfOrNull { id -> url(id)?.takeIf { it.startsWith("https://") } }?.let { put(provider, it) }
        }
    }

    private fun posterUrl(source: String?): String? = when {
        source == null -> null
        source.startsWith("https://") -> source
        source.startsWith("/") && !source.startsWith("//") -> origin + source.drop(1)
        else -> null
    }

    /** The number in the address of a title's page: /123-name.html */
    private fun pageId(path: String?): String? = path?.let { PAGE_ID.find(it)?.groupValues?.get(1) }

    private fun clean(name: String) = Parser.unescapeEntities(name, false).replace(SPACES, " ").trim()

    private companion object {
        val YEAR = Regex("""\d{4}""")
        val YEAR_SUFFIX = Regex("""\s*\(\d{4}\)$""")
        val SEASON_PAGE = Regex("""/\d+-(.+)-saison-\d+""")
        const val SEARCH_LIMIT = 20
        const val FILM_NUMBER = 999
        val NUMBER = Regex("""\d+""")
        val TAG_FORMAT = Regex("""s-\d+""")
        val PAGE_ID = Regex("""^/(\d+)-""")
        val ONCLICK = Regex("""location\.href='([^']+)'""")
        val UNNAMED = Regex("""[ée]pisode\s+\d+""", RegexOption.IGNORE_CASE)
        val SERIES_NAME = Regex("""-\s*(série|saison\s+\d+)$""", RegexOption.IGNORE_CASE)
        val SERIES_SUFFIX = Regex("""\s*-\s*série$""", RegexOption.IGNORE_CASE)
        val NEWS_ID = Regex("""[?&]newsid=(\d+)""")
        val PAGE = Regex("""[?&]cstart=(\d+)""")
        val SPACES = Regex("""\s+""")
    }
}
