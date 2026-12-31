package io.github.damienjacinto.fs11

import java.io.IOException
import java.net.URI
import java.net.URISyntaxException
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import org.jsoup.parser.Parser

/**
 * Anime-Sama, the other source of anime. Its catalogue has whole anime, and the
 * page of each one its seasons. Their ids are the addresses of their pages:
 * "as:frieren" for an anime, and "as:frieren/saison1" for one of its seasons.
 */
class AnimeSama(private val http: Http) : Catalog, CatalogSource {
    override val origin = ORIGIN

    override suspend fun get() = this
    override suspend fun forget() = Unit

    override fun titles(category: Category, filter: Filter?, order: Order, page: Int): TitlePage {
        val genre = (filter as? Genre)?.slug(Category.ANIME_SAMA)
        return list(
            "&tri=" + (if (order == Order.TOP_RATED) "note" else "ajout") +
                genre?.let { "&genre%5B%5D=" + encode(it) }.orEmpty(),
            page,
        )
    }

    override fun search(query: String, page: Int) = list("&search=" + encode(query), page)

    private fun list(choice: String, page: Int): TitlePage {
        val html = read("catalogue/?type%5B%5D=Anime$choice" + if (page > 1) "&page=$page" else "")
        val titles = CARD.findAll(html).map { match ->
            val (name, title, image) = match.destructured
            Title(ANIME_SAMA_ID + name, clean(title), image.takeIf(::isAddress), isSeries = true)
        }.distinctBy { it.id }.toList()
        val hasMore = PAGE.findAll(html).any { (it.groupValues[1].toIntOrNull() ?: 0) > page }
        return TitlePage(titles, hasMore && titles.isNotEmpty())
    }

    /** Those shown on the page of the anime, in its order. */
    override fun seasons(title: Title): List<Title> {
        val html = read(page(title.id))
        val name = NAME.find(html)?.groupValues?.get(1)?.let(::clean).orEmpty().ifEmpty { title.name }
        // The lists only have a wide image
        val poster = (POSTER.find(html) ?: IMAGE.find(html))?.groupValues?.get(1)?.takeIf(::isAddress)
        return withoutComments(html).mapNotNull(SEASON_LINE::find).map { match ->
            val (label, path) = match.destructured
            // "Saga 2 Alabasta [Episode 62 à 143]"
            val part = clean(label).let { it.replace(EPISODE_RANGE, "").ifEmpty { it } }
            Title("${title.seriesKey}/$path", "$name - $part", poster, isSeries = true, part = part)
        }.distinctBy { it.id }.toList()
    }

    /** A season can be in several parts, one after the other. */
    override fun seasonAfter(season: Title): Title? {
        val number = season.season ?: return null
        val seasons = seasons(season).filter { it.season != null }
        val next = seasons.getOrNull(seasons.indexOfFirst { it.id == season.id } + 1) ?: return null
        return next.takeIf { seasons.any { it.id == season.id } && (it.season == number || it.season == number + 1) }
    }

    /** Each version has a page, which says which others there are. */
    override fun episodes(id: String): Map<Version, List<Episode>> {
        val season = id.removePrefix(ANIME_SAMA_ID)
        if ('/' !in season) return emptyMap()
        fun page(version: Version) = read("catalogue/$season/${version.id}/")
        val (first, html) = try {
            Version.VOSTFR to page(Version.VOSTFR)
        } catch (_: IOException) {
            Version.VF to page(Version.VF) // a few only have it
        }
        val others = script(html, "languesDispo") as? JSONArray ?: JSONArray()
        val ids = (0 until others.length()).map(others::optString)
        return Version.entries.associateWith { version ->
            if (version == first) readEpisodes(html) else if (first == Version.VOSTFR && version.id in ids) readEpisodes(page(version)) else emptyList()
        }.filterValues { it.isNotEmpty() }
    }

    /** The site only gives the address of a player when asked for it. */
    override fun embedPage(embed: String): String {
        if (!embed.startsWith(LINK)) return embed
        val answer = try {
            JSONObject(http.get(embed, origin))
        } catch (e: JSONException) {
            throw IOException("Unexpected answer from Anime-Sama", e)
        }
        return answer.optString("u").takeIf(::isAddress) ?: throw IOException("No address: ${answer.optString("erreur")}")
    }

    override fun details(id: String): Details {
        val html = read(page(id))
        val genres = GENRES.find(html)?.groupValues?.get(1).orEmpty()
        return Details(
            description = clean(SYNOPSIS.find(html)?.groupValues?.get(1).orEmpty().replace(TAGS, " ")),
            year = YEAR.find(html)?.groupValues?.get(1).orEmpty(),
            length = "",
            minimumAge = "",
            genres = TEXT.findAll(genres).map { clean(it.groupValues[1]) }.filter(String::isNotEmpty).joinToString(", "),
            director = "",
            cast = "",
        )
    }

    private fun page(id: String) = "catalogue/${id.removePrefix(ANIME_SAMA_ID).substringBefore('/')}/"

    private fun read(path: String) = http.get(origin + path, origin)

    /**
     * Each player has a list of the episodes, eps1, eps2…: with "lien:" and a
     * number, whose player is in another list, or directly the address.
     */
    private fun readEpisodes(html: String): List<Episode> {
        val links = script(html, "epsMeta") as? JSONObject ?: JSONObject() // number: [host, 1 if deleted]
        val hosts = script(html, "lecteursInfos") as? JSONObject ?: JSONObject() // host: { nom, mort }
        val token = encode(script(html, "epsJeton") as? String ?: "")

        fun player(host: String): Provider? {
            val info = generateSequence(host.removePrefix("www.")) { it.substringAfter('.', "").ifEmpty { null } }
                .firstNotNullOfOrNull(hosts::optJSONObject) ?: return null
            return PLAYERS.find { info.optString("nom").lowercase() in it.ids }?.takeUnless { info.optBoolean("mort") }
        }

        val embeds = mutableMapOf<Int, MutableMap<Provider, String>>() // by episode
        for (match in EPISODES.findAll(html)) {
            val list = try {
                JSONArray(match.groupValues[1])
            } catch (_: JSONException) {
                continue
            }
            for (index in 0 until list.length()) {
                val embed = list.optString(index)
                val number = embed.removePrefix("lien:").takeIf { it != embed }
                val link = number?.let(links::optJSONArray)
                val host = if (number == null) hostOf(embed) else link?.optString(0)?.takeIf { link.optInt(1) == 0 }
                val player = host?.let(::player) ?: continue
                embeds.getOrPut(index + 1, ::mutableMapOf).putIfAbsent(player, if (number == null) embed else "${LINK}j=$token&l=$number")
            }
        }
        val labels = labels(html, count = EPISODES.findAll(html).maxOfOrNull { it.groupValues[1].count { char -> char == ',' } + 1 } ?: 0)
        return embeds.toSortedMap().map { (number, players) ->
            // In the order to try them
            val ordered = PLAYERS.mapNotNull { player -> players[player]?.let { player to it } }.toMap()
            Episode(number, "", ordered, labels.getOrNull(number - 1)?.takeIf { it != number.toString() })
        }
    }

    /**
     * What the site calls each of the [count] episodes: a season can go on from
     * the numbers of the one before, and special ones have names. Its page writes
     * them with creerListe(62, 143), newSP("12.5") and finirListe(1), which goes
     * on to the last one.
     */
    private fun labels(html: String, count: Int): List<String> {
        val labels = mutableListOf<String>()
        var named = 0
        for (call in withoutComments(html).flatMap(LABELS::findAll)) {
            val (name, arguments) = call.destructured
            val values = arguments.split(',').map { it.trim().trim('"', '\'') }
            val first = values.first().toIntOrNull()
            when (name) {
                "resetListe" -> {
                    labels.clear()
                    named = 0
                }
                "creerListe" -> {
                    val last = values.getOrNull(1)?.toIntOrNull()
                    if (first != null && last != null && last - first < count) (first..last).mapTo(labels) { it.toString() }
                }
                "finirListe" -> if (first != null) (first..count - named).mapTo(labels) { it.toString() }
                else -> {
                    labels += clean(values.first())
                    named++
                }
            }
        }
        return labels
    }

    companion object {
        const val ORIGIN = "https://anime-sama.tv/"

        /** Those of its players that can be played, in the order to try them. */
        val PLAYERS = listOf(Provider.VIDMOLY, Provider.VOE, Provider.UQLOAD)

        private const val LINK = "${ORIGIN}api/lien.php?"
        private val CARD = Regex("""data-url="/catalogue/([a-z0-9][a-z0-9-]*)/" data-cat="oeuvre" data-nom="([^"]*)" data-img="([^"]*)"""")
        private val PAGE = Regex("""[?&;]page=(\d+)""")
        private val NAME = Regex("""<h1[^>]*>([^<]*)</h1>""")
        private val POSTER = Regex("""<div class="oe-affiche">\s*<img src="([^"]+)"""")
        private val IMAGE = Regex("""<meta property="og:image" content="([^"]+)"""")
        private val SEASON_LINE = Regex("""^\s*panneauAnime\("([^"]+)",\s*"([a-z0-9][a-z0-9_-]*)/[a-z0-9]+"\)""")
        private val EPISODE_RANGE = Regex("""\s*\[[^]]*]$""")
        private val EPISODES = Regex("""var eps\d+\s*=\s*(\[[^]]*])""")
        private val LABELS = Regex("""\b(resetListe|creerListe|newSPF?|finirListe)\(\s*([^)]*?)\s*\)""")
        private val SYNOPSIS = Regex("""<p id="synopsisText"[^>]*>(.*?)</p>""", RegexOption.DOT_MATCHES_ALL)
        private val GENRES = Regex("""<div class="oe-genres">(.*?)</div>""", RegexOption.DOT_MATCHES_ALL)
        private val YEAR = Regex("""<p class="oe-meta">\s*(\d{4})""")
        private val TEXT = Regex(""">([^<>]+)<""")
        private val TAGS = Regex("""<[^>]*>""")
        private val SPACES = Regex("""\s+""")
        private val COMMENT = Regex("""/\*.*?\*/|<!--.*?-->|^\s*//.*""")

        private fun encode(text: String) = URLEncoder.encode(text, "UTF-8")
        private fun clean(text: String) = Parser.unescapeEntities(text, false).replace(SPACES, " ").trim()
        private fun isAddress(text: String) = text.startsWith("https://")

        private fun hostOf(address: String) = try {
            URI(address).host
        } catch (_: URISyntaxException) {
            null
        }

        /**
         * The lines of a page. New anime have the seasons 2 to 10 of a model in a
         * comment over several lines, which starts at the beginning of one: not in
         * the middle, where "image" and a star can follow a slash.
         */
        private fun withoutComments(html: String): Sequence<String> {
            var end: String? = null // of the comment it is in
            return html.lineSequence().toList().mapNotNull { line ->
                val closing = end
                if (closing != null) {
                    if (closing in line) end = null
                    return@mapNotNull null
                }
                val rest = line.replace(COMMENT, "")
                val start = rest.trimStart()
                end = if (start.startsWith("/*")) "*/" else if (start.startsWith("<!--")) "-->" else null
                rest.takeIf { end == null }
            }.asSequence()
        }

        /** What a script of the page gives to a variable, or null. */
        private fun script(html: String, name: String): Any? {
            val start = Regex("""var $name\s*=\s*""").find(html)?.range?.last ?: return null
            return try {
                JSONTokener(html.substring(start + 1)).nextValue()
            } catch (_: JSONException) {
                null
            }
        }
    }
}
