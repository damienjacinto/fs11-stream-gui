package io.github.damienjacinto.fs11

import java.io.IOException
import org.json.JSONException
import org.json.JSONObject

/** The site's API, on the given [domain]. */
class Site(private val domain: String, private val http: Http) {
    val origin get() = "https://$domain/"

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
}
