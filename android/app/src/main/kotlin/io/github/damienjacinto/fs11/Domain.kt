package io.github.damienjacinto.fs11

import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import java.io.IOException
import java.net.URI
import java.net.URISyntaxException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup

/**
 * The site of each side of the app. They change domain now and then: [source] has
 * the current one, and [first] is used until it could be read. The others are the
 * names of what is saved.
 */
enum class SiteSource(val source: String, val first: String, val known: String, val chosen: String) {
    /** Announces it on a page. */
    STREAM("https://fstream.info/", "fs11.site", "domain", "chosen_domain"),

    /** Always leads to it. */
    ANIME("https://french-manga.net/", "w16.french-manga.net", "anime_domain", "chosen_anime_domain"),
}

private val DOMAIN = Regex("""([a-z0-9-]+\.)+[a-z][a-z0-9-]+""")

/** The domain in a web address or typed by itself, or null if there is none. */
internal fun parseDomain(text: String): String? {
    val value = text.trim().lowercase()
    val host = try {
        URI(if ("://" in value) value else "https://$value").host
    } catch (_: URISyntaxException) {
        null
    }
    return host?.takeIf(DOMAIN::matches)
}

/** The current domain of this site. */
internal fun fetchDomain(site: SiteSource, http: Http): String {
    val address = when (site) {
        SiteSource.STREAM -> Jsoup.parse(http.get(site.source, site.source)).getElementById("mainUrl")?.attr("href").orEmpty()
        SiteSource.ANIME -> http.follow(site.source)
    }
    return parseDomain(address) ?: throw IOException("No domain found on ${site.source}")
}

/**
 * Gives one of the sites on its current domain, read once each time the app starts,
 * unless the user chose one.
 */
class CurrentSite(private val source: SiteSource, private val settings: SharedPreferences, private val http: Http) : CatalogSource {
    private val mutex = Mutex()
    private var site: Site? = null

    /** The domain the user chose, or null to read the current one. */
    val chosen: String? get() = settings.getString(source.chosen, null)

    /** Where the current domain is found. */
    val announcedBy: String get() = parseDomain(source.source).orEmpty()

    /** Whether the last reading failed, and the domain known before is in use. */
    var isOutdated = false
        private set

    suspend fun choose(domain: String?) {
        settings.edit { putString(source.chosen, domain) }
        forget()
    }

    override suspend fun get(): Site = mutex.withLock {
        site ?: Site(withContext(Dispatchers.IO) { currentDomain() }, http, isAnime = source == SiteSource.ANIME).also { site = it }
    }

    /** Read the domain again next time: the known one may have stopped working. */
    override suspend fun forget() = mutex.withLock { site = null }

    private fun currentDomain(): String {
        isOutdated = false
        chosen?.let {
            Log.i(TAG, "Domain chosen: $it")
            return it
        }
        return try {
            fetchDomain(source, http).also {
                Log.i(TAG, "Domain: $it")
                settings.edit { putString(source.known, it) }
            }
        } catch (e: IOException) {
            isOutdated = true
            val known = settings.getString(source.known, null) ?: source.first
            Log.e(TAG, "Domain not read, keeping $known", e)
            known
        }
    }

    companion object {
        /** All that is saved for the sites. */
        val KEYS = SiteSource.entries.flatMap { listOf(it.known, it.chosen) }.toSet()
    }
}
