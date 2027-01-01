package io.github.damienjacinto.fs11

import android.util.Log
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONException
import org.json.JSONObject
import org.jsoup.parser.Parser

/** Where Okoo's pages and APIs are: France Télévisions' own, or the fakes of the tests. */
data class OkooHosts(
    val site: String = "https://www.france.tv/",
    val yatta: String = "https://api-front.yatta.francetv.fr/standard/publish/taxonomies",
    val player: String = "https://player.webservices.francetelevisions.fr/v1/videos",
)

/**
 * The Children side: Okoo, the kids' offer of France Télévisions (france.tv).
 * Replays only: no ads, no DRM, France only. The desktop app does the same, in okoo.js.
 *
 * - The lists are the programmes and films of france.tv/enfants/, by age, with
 *   their posters (signed addresses of the site's image server).
 * - A programme has seasons (links on its page); a season's episodes come from
 *   the Yatta API, which also lists replays that are gone or not out yet, so
 *   each one is checked with the player API and only those playable now are kept.
 * - A film is a page with its video id.
 *
 * An episode's "embed" is its video id, and [embedPage] the address of the player
 * API for it, which [Provider.OKOO] reads.
 *
 * Ids: "ok:p:<path>" a whole programme, "ok:s:<path>" a season (or a programme
 * without seasons), "ok:f:<path>" a film. <path> is that of the site's page.
 */
class Okoo(private val hosts: OkooHosts = OkooHosts(), private val fetch: (String) -> String = ::download) : Catalog, CatalogSource {
    override val origin = hosts.site
    override suspend fun get() = this
    override suspend fun forget() = Unit

    override fun titles(category: Category, filter: Filter?, order: Order, page: Int): TitlePage {
        if (page > 1) return TitlePage(emptyList(), false)
        return TitlePage(programmes(filter as? KidsAge, series = category.isSeries, query = null), false)
    }

    override fun search(query: String, page: Int): TitlePage {
        if (page > 1) return TitlePage(emptyList(), false)
        return TitlePage(programmes(null, series = null, query = query), false)
    }

    private fun agePage(age: KidsAge?) = if (age == null) "${hosts.site}enfants/" else "${hosts.site}enfants/${age.slug}/"

    /** The programmes ([series]) or the films of the kids' pages, for an age, or those matching [query]. */
    private fun programmes(age: KidsAge?, series: Boolean?, query: String?): List<Title> {
        val pages = if (age == null) listOf(null) + KidsAge.entries else listOf(age)
        val wanted = query?.let(::simplify)
        val all = pages.flatMap { shelvesOf(agePage(it)) }
        // A podcast or a tutorial is left out even when another shelf has it too;
        // the Podcasts shelf is on the main page only
        val main = if (null in pages) emptyList() else shelvesOf(agePage(null))
        val leftOut = (all + main).filter { (shelf, _) -> LEFT_OUT.containsMatchIn(shelf) }.flatMap { (_, titles) -> titles.map { it.id } }.toSet()
        val found = LinkedHashMap<String, Title>()
        for ((shelf, titles) in all) {
            if (LEFT_OUT.containsMatchIn(shelf)) continue
            for (title in titles) {
                if (title.id in leftOut) continue
                if (wanted != null && wanted !in simplify(title.name)) continue
                if (series != null && title.isSeries != series) continue
                found.putIfAbsent(title.id, title)
            }
        }
        return found.values.toList()
    }

    override fun details(id: String): Details {
        val path = pathOf(if (isFilm(id)) id else okooWholeId(id))
        val html = fetch(hosts.site + path + if (isFilm(id)) "" else "/")
        return Details(clean(DESCRIPTION.find(html)?.groupValues?.get(1).orEmpty()), "", "", "", "", "", "")
    }

    override fun seasons(title: Title): List<Title> {
        val path = pathOf(okooWholeId(title.id))
        val name = title.name.replace(SEASON_SUFFIX, "")
        val html = fetch("${hosts.site}$path/")
        val found = sortedMapOf<Int, String>()
        for (match in seasonLink(path).findAll(html)) {
            val number = match.groupValues[2].toIntOrNull() ?: continue
            found.putIfAbsent(number, match.groupValues[1])
        }
        if (found.isEmpty()) return listOf(Title("${OKOO_ID}s:$path", name, title.poster, isSeries = true))
        return found.map { (number, part) -> Title("${OKOO_ID}s:$path/$part", "$name - Saison $number", title.poster, isSeries = true) }
    }

    override fun seasonAfter(season: Title): Title? {
        val seasons = seasons(season)
        val index = seasons.indexOfFirst { it.id == season.id }
        return if (index >= 0) seasons.getOrNull(index + 1) else null
    }

    /** What [episodes] found, by season, for a few minutes: playing and going on ask again. */
    private val checked = ConcurrentHashMap<String, Pair<Long, Map<Version, List<Episode>>>>()

    /** A season's episodes that can be played now, checked with the player API. A film has one. */
    override fun episodes(id: String): Map<Version, List<Episode>> {
        if (isFilm(id)) return filmVideo(id)?.let { mapOf(Version.VF to listOf(Episode(1, "", mapOf(Provider.OKOO to it)))) }.orEmpty()
        checked[id]?.let { (at, found) -> if (System.currentTimeMillis() - at < CACHE_MS) return found }
        return checkEpisodes(id).also { checked[id] = System.currentTimeMillis() to it }
    }

    override fun embedPage(embed: String): String {
        val query = "country_code=FR&device_type=mobile&os=ios&browser=safari&browser_version=16" +
            "&player_version=1&domain=www.france.tv&diffusion_mode=tunnel_first"
        // As Safari on iOS, it gives HLS rather than DASH
        return "${hosts.player}/$embed?$query"
    }

    private fun checkEpisodes(id: String): Map<Version, List<Episode>> {
        val listed = listEpisodes(id)
        val playable = runBlocking {
            val limit = Semaphore(PARALLEL_CHECKS)
            listed.map { episode ->
                async(Dispatchers.IO) { if (limit.withPermit { canPlay(episode.siId) }) episode else null }
            }.awaitAll().filterNotNull()
        }
        if (playable.isEmpty()) return emptyMap()
        // Without numbers, or with the same ones (several seasons), they go in order
        val numbers = playable.map { it.number }
        val inOrder = numbers.any { it <= 0 } || numbers.toSet().size != numbers.size
        val episodes = playable.mapIndexed { index, it -> Episode(if (inOrder) index + 1 else it.number, it.name, mapOf(Provider.OKOO to it.siId)) }
        return mapOf(Version.VF to episodes.sortedBy { it.number })
    }

    /** The video id of a film's page. */
    private fun filmVideo(id: String): String? = VIDEO_ID.find(fetch(hosts.site + pathOf(id)).replace("\\\"", "\""))?.groupValues?.get(1)

    private data class Listed(val number: Int, val name: String, val siId: String)

    /** The replays of a season from the Yatta API, visible or not, in order. */
    private fun listEpisodes(id: String): List<Listed> {
        val slug = URLEncoder.encode(pathOf(id).replace("/", "_"), "UTF-8")
        val out = mutableListOf<Listed>()
        val seen = HashSet<String>()
        for (page in 0 until MAX_PAGES) {
            val url = "${hosts.yatta}/$slug/contents/?filter=only-visible,with-no-vod,only-replay&sort=episode:asc&size=100&page=$page"
            val json = try {
                JSONObject(fetch(url))
            } catch (e: IOException) {
                if (page == 0) throw e
                break
            } catch (e: JSONException) {
                break
            }
            val result = json.optJSONArray("result") ?: break
            for (i in 0 until result.length()) {
                val item = result.optJSONObject(i) ?: continue
                val siId = mediaSiId(item) ?: continue
                if (seen.add(siId)) out.add(Listed(item.optInt("episode", 0), clean(item.optString("title")), siId))
            }
            if (json.optJSONObject("cursor")?.isNull("next") != false) break
        }
        return out
    }

    private fun mediaSiId(item: JSONObject): String? {
        val medias = item.optJSONArray("content_has_medias") ?: return null
        return (0 until medias.length()).map { medias.optJSONObject(it)?.optJSONObject("media")?.optString("si_id").orEmpty() }
            .firstOrNull { it.isNotEmpty() }
    }

    private fun canPlay(siId: String): Boolean = try {
        JSONObject(fetch(embedPage(siId))).optJSONObject("video")?.optString("url").orEmpty().isNotEmpty()
    } catch (e: IOException) { // when a replay is gone or not out yet
        false
    } catch (e: JSONException) {
        false
    }

    // --- The pages of the kids' lists ---------------------------------------

    private val cache = ConcurrentHashMap<String, Pair<Long, List<Pair<String, List<Title>>>>>()

    /** The cards of a page, by shelf, kept for a few minutes. */
    private fun shelvesOf(url: String): List<Pair<String, List<Title>>> {
        cache[url]?.let { (at, shelves) -> if (System.currentTimeMillis() - at < CACHE_MS) return shelves }
        val shelves = try {
            readShelves(fetch(url))
        } catch (e: IOException) {
            Log.e(TAG, "Okoo: no answer from $url", e)
            throw e
        }
        cache[url] = System.currentTimeMillis() to shelves
        return shelves
    }

    /** The cards of each shelf: the page is split on its <h2> headings. */
    private fun readShelves(html: String): List<Pair<String, List<Title>>> {
        val out = mutableListOf<Pair<String, List<Title>>>()
        for (chunk in html.split("<h2").drop(1)) {
            val headEnd = chunk.indexOf("</h2>")
            val open = chunk.indexOf('>') // past the rest of the <h2 ...> tag
            if (headEnd < 0 || open < 0 || open > headEnd) continue
            val shelf = clean(chunk.substring(open + 1, headEnd).replace(HTML_TAG, " "))
            val cards = mutableListOf<Title>()
            for (match in CARD.findAll(chunk.substring(headEnd))) {
                val path = match.groupValues[1].trim('/')
                val id = "$OKOO_ID${if (path.endsWith(".html")) "f" else "p"}:$path"
                if (PODCAST.containsMatchIn(match.value)) {
                    cards.add(Title(id, "", null, isSeries = false)) // only to be left out
                    continue
                }
                val name = clean(NAME.find(match.value)?.groupValues?.get(1).orEmpty())
                val poster = (SMALL_IMAGE.find(match.value) ?: IMAGE.find(match.value))?.value?.replace("&amp;", "&")
                cardOf(path, name, poster, shelf)?.let(cards::add)
            }
            out.add(shelf to cards.distinctBy { it.id })
        }
        return out.map { (shelf, cards) -> shelf to if (LEFT_OUT.containsMatchIn(shelf)) cards else cards.filter { it.name.isNotEmpty() } }
    }

    private fun cardOf(path: String, name: String, poster: String?, shelf: String): Title? {
        if (name.isEmpty() || NOT_PROGRAMME.containsMatchIn("/$path")) return null
        return if (path.endsWith(".html")) {
            // Films only: the episodes of the shelves are in their programmes
            if (!FILMS.containsMatchIn(shelf)) null else Title("${OKOO_ID}f:$path", name, poster, isSeries = false)
        } else {
            Title("${OKOO_ID}p:$path", name, poster, isSeries = true)
        }
    }

    private companion object {
        const val TIMEOUT = 12_000 // ms
        const val CACHE_MS = 10 * 60 * 1000L
        const val MAX_PAGES = 6
        const val PARALLEL_CHECKS = 8
        val HTML_TAG = Regex("""<[^>]+>""")
        val CARD = Regex("""<a data-card-link="true"[^>]*href="([^"]+)"[\s\S]*?</a>""")
        val PODCAST = Regex(""">\s*PODCAST\s*<""")
        val NAME = Regex("""<span[^>]*>([^<]+)</span>""")
        val FILMS = Regex("""films""", RegexOption.IGNORE_CASE)
        val SEASON_SUFFIX = Regex("""\s*-\s*saison\s+\d+.*$""", RegexOption.IGNORE_CASE)
        // Shelves without cartoons or series: podcasts, tutorials, games, magazines…
        val LEFT_OUT = Regex(
            """podcast|tuto|fort boyard|savoir plus|pourrait [êe]tre nous|collections|okoo-koo|joue avec|prodige|comprendre""",
            RegexOption.IGNORE_CASE,
        )
        // Pages that are not for kids, or not programmes
        val NOT_PROGRAMME = Regex("""^/(collection|jeux-et-divertissements|documentaires|info|sport)/""")
        val SMALL_IMAGE = Regex("""https://medias\.france\.tv/[^"'\s]+?/400x0/[^"'\s]+""")
        val IMAGE = Regex("""https://medias\.france\.tv/[^"'\s]+""")
        val DESCRIPTION = Regex("""<meta name="description" content="([^"]*)"""")
        val VIDEO_ID = Regex(""""id":"([a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12})"""")

        fun seasonLink(path: String) = Regex("""href="/${Regex.escape(path)}/([a-z0-9-]*saison-(\d+))/?"""")

        /** The kids' pages are made for a desktop browser: ask as one. */
        fun download(url: String): String {
            val connection = URL(url).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = TIMEOUT
                connection.readTimeout = TIMEOUT
                connection.setRequestProperty("User-Agent", DESKTOP_UA)
                connection.setRequestProperty("Accept-Language", "fr-FR,fr;q=0.9")
                if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${connection.responseCode} for ${connection.url.host}")
                return connection.inputStream.bufferedReader().use { it.readText() }
            } finally {
                connection.disconnect()
            }
        }

        const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    }
}

/** The ages of the kids' pages of france.tv. */
enum class KidsAge(val slug: String) : Filter {
    AGE_3_5("trois-cinq-ans"),
    AGE_6_8("six-huit-ans"),
    AGE_9_12("neuf-douze-ans"),
}

internal const val OKOO_ID = "ok:"
private fun pathOf(id: String) = id.substring(OKOO_ID.length + 2)
private fun isFilm(id: String) = id.startsWith("${OKOO_ID}f:")
private fun clean(text: String) = Parser.unescapeEntities(text, false).replace(Regex("""\s+"""), " ").trim()
private fun simplify(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("""\p{M}+"""), "").lowercase()

/** The whole programme of an Okoo season, or the id itself for a film or a programme. */
internal fun okooWholeId(id: String): String {
    if (!id.startsWith("${OKOO_ID}s:")) return id
    return "${OKOO_ID}p:" + pathOf(id).replace(Regex("""/[^/]*saison-\d+$"""), "")
}

/** The signed, DRM-free HLS address of a video, from the answer of the player API at [api]. */
internal fun okooStream(api: String, http: Http): Stream? {
    val video = try {
        JSONObject(http.get(api, "https://www.france.tv/")).optJSONObject("video")
    } catch (e: JSONException) {
        throw IOException("France.tv sent no video", e)
    } ?: return null
    if (video.optBoolean("drm")) return null
    val url = video.optString("url").ifEmpty { return null }
    val token = video.optJSONObject("token")?.optString("akamai").orEmpty()
    if (token.isEmpty()) return Stream(url, "https://www.france.tv/")
    val signed = try {
        JSONObject(http.get("$token&url=${URLEncoder.encode(url, "UTF-8")}", "https://www.france.tv/")).optString("url").ifEmpty { url }
    } catch (e: JSONException) {
        url
    }
    return Stream(signed, "https://www.france.tv/")
}
