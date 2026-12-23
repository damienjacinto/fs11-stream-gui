package io.github.damienjacinto.fs11

import java.io.IOException
import org.json.JSONException
import org.json.JSONObject
import org.jsoup.Jsoup

/** A film, or one season of a series. */
data class Title(val id: String, val name: String, val poster: String?, val isSeries: Boolean)

/** One page of a list, and whether another one follows. */
data class TitlePage(val titles: List<Title>, val hasMore: Boolean)

/** The site's lists. [slug] names them in the address of their pages. */
enum class Category(val slug: String, val isSeries: Boolean) {
    FILMS("top-film", false),
    SERIES("sries-du-moment", true),
    TOP_SERIES("s-tv", true),
}

/** The site's pages and API, on the given [domain]. */
class Site(private val domain: String, private val http: Http) {
    val origin get() = "https://$domain/"

    /** One page of a list; the first one is number 1. */
    fun titles(category: Category, page: Int): TitlePage {
        val start = if (page > 1) "cstart=$page&" else ""
        val html = http.get("${origin}index.php?${start}do=cat&category=${category.slug}", origin)
        val document = Jsoup.parse(html)
        val titles = document.select("a.short-poster[href]").mapNotNull { link ->
            val id = NEWS_ID.find(link.attr("href"))?.groupValues?.get(1) ?: return@mapNotNull null
            val poster = link.selectFirst("img")?.attr("src").orEmpty()
            Title(
                id = id,
                name = link.attr("alt").replace(SPACES, " ").trim(),
                poster = when {
                    poster.startsWith("https://") -> poster
                    poster.startsWith("/") && !poster.startsWith("//") -> origin + poster.drop(1)
                    else -> null
                },
                isSeries = category.isSeries,
            )
        }
        val hasMore = document.select("a[href*=cstart=]").any { link ->
            (PAGE.find(link.attr("href"))?.groupValues?.get(1)?.toIntOrNull() ?: 0) > page
        }
        return TitlePage(titles.distinctBy { it.id }, hasMore && titles.isNotEmpty())
    }

    /** The embed page of a film on each player that has it. Empty if there is none yet. */
    fun filmEmbeds(id: String): Map<Provider, String> {
        val text = http.get("${origin}engine/ajax/film_api.php?id=$id", origin)
        val json = try {
            JSONObject(text)
        } catch (e: JSONException) {
            throw IOException("Unexpected answer from the site", e)
        }
        // PHP writes an empty object as [], which optJSONObject turns into null
        val players = json.optJSONObject("players") ?: return emptyMap()
        return buildMap {
            for (provider in Provider.entries) {
                val url = players.optJSONObject(provider.id)?.optString("default").orEmpty()
                if (url.startsWith("https://")) put(provider, url)
            }
        }
    }

    private companion object {
        val NEWS_ID = Regex("""[?&]newsid=(\d+)""")
        val PAGE = Regex("""[?&]cstart=(\d+)""")
        val SPACES = Regex("""\s+""")
    }
}
