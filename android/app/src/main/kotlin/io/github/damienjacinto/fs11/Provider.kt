package io.github.damienjacinto.fs11

/** A video to play: its HLS playlist, and the embed page it comes from. */
data class Stream(val url: String, val referer: String)

/**
 * The players of the sites that can be played, in the order to try them. The others
 * are protected against bots or hide the address of the video.
 */
enum class Provider(val id: String, val label: String) {
    VIDZY("vidzy", "Vidzy") {
        // var SRC="https:\/\/host\/master.m3u8?s=TOKEN&e=EXPIRY";
        private val source = Regex("""\bSRC\s*=\s*"(https?:[^"]+?master\.m3u8[^"]*)"""", RegexOption.IGNORE_CASE)

        override fun findPlaylist(page: String) = source.find(page)?.groupValues?.get(1)?.replace("\\/", "/")
            ?: findPacked(page) // the anime site has a few of Luluvid's here
    },

    UQLOAD("uqload", "Uqload") {
        override fun findPlaylist(page: String) = findPacked(page)
    },

    LULUVID("luluvid", "Luluvid") {
        override fun findPlaylist(page: String) = findPacked(page)
    };

    /** The address of the HLS playlist in the player's embed page, or null. */
    abstract fun findPlaylist(page: String): String?

    companion object {
        /** Those of the site of each side of the app. */
        fun of(isAnime: Boolean): List<Provider> = listOf(VIDZY, if (isAnime) LULUVID else UQLOAD)
    }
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
