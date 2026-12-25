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

private const val ANNOUNCEMENTS = "https://fstream.info/"
private const val DEFAULT_DOMAIN = "fs11.site"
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

/** The site changes domain now and then: read the current one where it is announced. */
internal fun fetchDomain(http: Http): String {
    val link = Jsoup.parse(http.get(ANNOUNCEMENTS, ANNOUNCEMENTS)).getElementById("mainUrl")
    return parseDomain(link?.attr("href").orEmpty()) ?: throw IOException("No domain found on $ANNOUNCEMENTS")
}

/**
 * Gives the site on its current domain, read once each time the app starts,
 * unless the user chose one.
 */
class CurrentSite(private val settings: SharedPreferences, private val http: Http) {
    private val mutex = Mutex()
    private var site: Site? = null

    /** The domain the user chose, or null to read the current one. */
    val chosen: String? get() = settings.getString(CHOSEN, null)

    /** Whether the last reading failed, and the domain known before is in use. */
    var isOutdated = false
        private set

    suspend fun choose(domain: String?) {
        settings.edit { putString(CHOSEN, domain) }
        forget()
    }

    suspend fun get(): Site = mutex.withLock {
        site ?: Site(withContext(Dispatchers.IO) { currentDomain() }, http).also { site = it }
    }

    /** Read the domain again next time: the known one may have stopped working. */
    suspend fun forget() = mutex.withLock { site = null }

    private fun currentDomain(): String {
        isOutdated = false
        chosen?.let {
            Log.i(TAG, "Domain chosen: $it")
            return it
        }
        return try {
            fetchDomain(http).also {
                Log.i(TAG, "Domain: $it")
                settings.edit { putString(KEY, it) }
            }
        } catch (e: IOException) {
            isOutdated = true
            val known = settings.getString(KEY, null) ?: DEFAULT_DOMAIN
            Log.e(TAG, "Domain not read, keeping $known", e)
            known
        }
    }

    companion object {
        private const val KEY = "domain"
        private const val CHOSEN = "chosen_domain"

        /** All that it saves. */
        val KEYS = setOf(KEY, CHOSEN)
    }
}
