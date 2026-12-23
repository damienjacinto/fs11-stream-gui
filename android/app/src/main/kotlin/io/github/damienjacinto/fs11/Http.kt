package io.github.damienjacinto.fs11

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Gets the text of a page. Throws an [IOException] if that fails. */
fun interface Http {
    fun get(url: String, referer: String): String
}

object WebHttp : Http {
    private const val TIMEOUT = 10_000 // ms
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    override fun get(url: String, referer: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT
            connection.readTimeout = TIMEOUT
            connection.setRequestProperty("User-Agent", USER_AGENT)
            connection.setRequestProperty("Referer", referer)
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) throw IOException("HTTP $code for ${connection.url.host}")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
