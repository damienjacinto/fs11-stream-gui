package io.github.damienjacinto.fs11

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Gets the text of a page. Throws an [IOException] if that fails. */
fun interface Http {
    /** With a [form], it is sent as a POST request. */
    fun request(url: String, referer: String, form: Map<String, String>?): String

    /** The address that [url] redirects to. */
    fun follow(url: String): String = url

    /** The answer to [body], a JSON text. */
    fun postJson(url: String, referer: String, body: String): String = throw IOException("Not available")
}

fun Http.get(url: String, referer: String) = request(url, referer, null)

object WebHttp : Http {
    private const val TIMEOUT = 10_000 // ms

    /** Luluvid only gives a video to the browser that asked for its page. */
    const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    override fun request(url: String, referer: String, form: Map<String, String>?): String = connect(url) { connection ->
        connection.setRequestProperty("Referer", referer)
        if (form != null) {
            val body = form.entries.joinToString("&") { (key, value) -> "$key=${URLEncoder.encode(value, "UTF-8")}" }
            connection.doOutput = true // makes it a POST
            connection.outputStream.use { it.write(body.toByteArray()) }
        }
        checkAnswer(connection)
        connection.inputStream.bufferedReader().use { it.readText() }
    }

    override fun postJson(url: String, referer: String, body: String): String = connect(url) { connection ->
        connection.setRequestProperty("Referer", referer)
        connection.setRequestProperty("Content-Type", "application/json")
        connection.doOutput = true // makes it a POST
        connection.outputStream.use { it.write(body.toByteArray()) }
        checkAnswer(connection)
        connection.inputStream.bufferedReader().use { it.readText() }
    }

    override fun follow(url: String): String = connect(url) { connection ->
        connection.requestMethod = "HEAD"
        checkAnswer(connection)
        connection.url.toString()
    }

    private fun <T> connect(url: String, use: (HttpURLConnection) -> T): T {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT
            connection.readTimeout = TIMEOUT
            connection.setRequestProperty("User-Agent", USER_AGENT)
            return use(connection)
        } finally {
            connection.disconnect()
        }
    }

    private fun checkAnswer(connection: HttpURLConnection) {
        val code = connection.responseCode
        if (code != HttpURLConnection.HTTP_OK) throw IOException("HTTP $code for ${connection.url.host}")
    }
}
