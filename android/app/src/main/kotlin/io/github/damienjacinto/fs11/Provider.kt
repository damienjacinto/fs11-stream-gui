package io.github.damienjacinto.fs11

import java.io.IOException
import java.util.Base64
import org.json.JSONException
import org.json.JSONObject

/** A video to play: its HLS playlist, and the embed page it comes from. */
data class Stream(val url: String, val referer: String)

/**
 * The players of the sites that can be played, in the order to try them. The others
 * are protected against bots or hide the address of the video. [ids] are the
 * names that the sites give them.
 */
enum class Provider(val label: String, vararg val ids: String) {
    VIDZY("Vidzy", "vidzy") {
        // var SRC="https:\/\/host\/master.m3u8?s=TOKEN&e=EXPIRY";
        private val source = Regex("""\bSRC\s*=\s*"(https?:[^"]+?master\.m3u8[^"]*)"""", RegexOption.IGNORE_CASE)

        override fun findPlaylist(page: String) = source.find(page)?.groupValues?.get(1)?.replace("\\/", "/")
            ?: findPacked(page) // the anime site has a few of Luluvid's here
    },

    UQLOAD("Uqload", "uqload") {
        override fun findPlaylist(page: String) = findPacked(page)
    },

    /** Only on Anime-Sama. */
    VIDMOLY("Vidmoly", "vidmoly") {
        // sources: [{ file: 'https://host/…/master.m3u8?t=TOKEN' }]
        private val source = Regex("""\bsources\s*:\s*\[\s*\{\s*file\s*:\s*['"](https://[^'"]+?\.m3u8[^'"]*)""")

        override fun findPlaylist(page: String) = source.find(page)?.groupValues?.get(1)
    },

    LULUVID("Luluvid", "luluvid") {
        // The anime site has a few of Filemoon's here
        override fun findStream(embed: String, referer: String, http: Http) =
            if (embed.startsWith("https://vidara")) FILEMOON.findStream(embed, referer, http) else super.findStream(embed, referer, http)

        override fun findPlaylist(page: String) = findPacked(page)
    },

    VOE("VOE", "voe") {
        // window.location.href = 'https://domain-of-the-day/e/CODE';
        private val next = Regex("""window\.location\.href\s*=\s*'(https://[^']+)'""")
        private val hidden = Regex("""<script type="application/json">\s*\["([^"]+)"]\s*</script>""")

        /** Its pages first send to the domain of the day. */
        override fun findStream(embed: String, referer: String, http: Http): Stream? {
            var address = embed
            var from = referer
            repeat(MAX_MOVES) {
                val page = http.get(address, from)
                if (hidden.containsMatchIn(page)) return findPlaylist(page)?.let { Stream(it, address) }
                from = address
                address = next.find(page)?.groupValues?.get(1) ?: return null
            }
            return null
        }

        override fun findPlaylist(page: String): String? {
            val text = hidden.find(page)?.groupValues?.get(1) ?: return null
            return try {
                playlist(JSONObject(decodeVoe(text)).optString("source"))
            } catch (e: IllegalArgumentException) { // hidden in another way
                null
            } catch (e: JSONException) {
                null
            }
        }
    },

    /** The site has another name for it in the series. */
    FILEMOON("Filemoon", "filmoon", "netu") {
        private val page = Regex("""^(https://[^/]+)/e/([A-Za-z0-9]+)""")

        /** Its page asks its server for the video, with the code at the end of its address. */
        override fun findStream(embed: String, referer: String, http: Http): Stream? {
            val address = http.follow(embed)
            val (origin, code) = page.find(address)?.destructured ?: return null
            val answer = http.postJson("$origin/api/stream", address, JSONObject().put("filecode", code).toString())
            return try {
                playlist(JSONObject(answer).optString("streaming_url"))?.let { Stream(it, address) }
            } catch (e: JSONException) {
                throw IOException("Filemoon did not send its video", e)
            }
        }

        override fun findPlaylist(page: String): String? = null // it is not there
    },

    /** Okoo (france.tv): the "embed" is the address of the player API for the video, which signs it. */
    OKOO("Okoo", "okoo") {
        override fun findStream(embed: String, referer: String, http: Http): Stream? = okooStream(embed, http)

        override fun findPlaylist(page: String): String? = null // not a page
    };

    /** The address of the HLS playlist in the player's page, or null. */
    abstract fun findPlaylist(page: String): String?

    /** The video of the page at [embed], reached from [referer], or null. */
    open fun findStream(embed: String, referer: String, http: Http): Stream? =
        findPlaylist(http.get(embed, referer))?.let { Stream(it, embed) }

    companion object {
        /** Those of the site of each side of the app. Anime-Sama has [AnimeSama.PLAYERS]. */
        fun of(isAnime: Boolean): List<Provider> =
            if (isAnime) listOf(VIDZY, LULUVID) else listOf(VIDZY, UQLOAD, VOE, FILEMOON)
    }
}

/** The number of pages of VOE to go through. */
private const val MAX_MOVES = 4

private fun playlist(url: String) = url.takeIf { it.startsWith("https://") && ".m3u8" in it }

private val VOE_MARKS = listOf("@$", "^^", "~@", "%?", "*~", "!!", "#&")

/**
 * VOE writes the details of its video as a JSON text that it hid: with ROT13,
 * marks put in, base64, each character moved by 3, reversed, then base64 again.
 */
internal fun decodeVoe(hidden: String): String {
    val turned = hidden.map { char ->
        when (char) {
            in 'a'..'z' -> 'a' + (char - 'a' + 13) % 26
            in 'A'..'Z' -> 'A' + (char - 'A' + 13) % 26
            else -> char
        }
    }.joinToString("")
    val text = VOE_MARKS.fold(turned) { rest, mark -> rest.replace(mark, "") }
    val moved = String(Base64.getDecoder().decode(text), Charsets.ISO_8859_1).map { it - 3 }.joinToString("").reversed()
    return String(Base64.getDecoder().decode(moved), Charsets.UTF_8)
}

// A script packed as }('code',base,count,'words'.split('|')
private val PACKED = Regex("""\}\('(.*?)',(\d+),\d+,'(.*?)'\.split\('\|'\)""", RegexOption.DOT_MATCHES_ALL)
private val PACKED_SOURCE = Regex("""file:\s*"(https?://[^"]+?\.m3u8[^"]*)"""")

private fun findPacked(page: String): String? = PACKED.findAll(page).firstNotNullOfOrNull { match ->
    val (code, base, words) = match.destructured
    PACKED_SOURCE.find(unpack(code, base.toInt(), words.split("|")))?.groupValues?.get(1)
}

private const val DIGITS = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
private val WORD = Regex("""\b\w+\b""")

/** Put back the words of a packed script: each is replaced by its index, written in [base]. */
internal fun unpack(code: String, base: Int, words: List<String>): String = WORD.replace(code) { match ->
    var index = 0L
    for (char in match.value) {
        val digit = DIGITS.indexOf(char)
        if (digit !in 0 until base || index > words.size) return@replace match.value
        index = index * base + digit
    }
    words.getOrNull(index.toInt())?.ifEmpty { null } ?: match.value
}
