package io.github.damienjacinto.fs11

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProviderTest {
    @Test
    fun `vidzy address is unescaped`() {
        val page = """<script>var SRC="https:\/\/u1.example.org\/hls\/abc\/master.m3u8?s=TOK&e=123";</script>"""
        assertEquals("https://u1.example.org/hls/abc/master.m3u8?s=TOK&e=123", Provider.VIDZY.findPlaylist(page))
    }

    @Test
    fun `uqload and luluvid addresses are unpacked`() {
        // "a" is word 10 in base 36, and "zz" is past the end of the list
        val page = """eval(function(p,a,c,k,e,d){return p}('0("1").2({3:[{4:"5://6.7/8.9?t=a&z=zz"}]})',36,11,""" +
            """'jwplayer|vplayer|setup|sources|file|https|s1|example|master|m3u8|TOK'.split('|')))"""
        for (provider in listOf(Provider.UQLOAD, Provider.LULUVID)) {
            assertEquals("https://s1.example/master.m3u8?t=TOK&z=zz", provider.findPlaylist(page))
        }
    }

    @Test
    fun `words outside the list are kept`() {
        assertEquals("zero 1 zz _a", unpack("0 1 zz _a", 36, listOf("zero", "")))
        assertEquals("zzzzzzzzzzzzzzzzzzzzzzzz", unpack("zzzzzzzzzzzzzzzzzzzzzzzz", 62, listOf("zero")))
    }

    @Test
    fun `pages without a video give nothing`() {
        for (provider in Provider.entries) assertNull(provider.findPlaylist("<html>File was deleted</html>"))
    }

    /** The opposite of [decodeVoe]. */
    private fun hide(text: String): String {
        val encoder = Base64.getEncoder()
        val moved = encoder.encodeToString(text.toByteArray()).reversed().map { it + 3 }.joinToString("")
        val turned = encoder.encodeToString(moved.toByteArray(Charsets.ISO_8859_1)).map { char ->
            when (char) {
                in 'a'..'z' -> 'a' + (char - 'a' + 13) % 26
                in 'A'..'Z' -> 'A' + (char - 'A' + 13) % 26
                else -> char
            }
        }.joinToString("")
        return turned.chunked(7).joinToString("%?")
    }

    @Test
    fun `voe is followed to its page of the day`() {
        val video = """{"title":"L'été","source":"https://cdn.example/master.m3u8?t=1"}"""
        assertEquals(video, decodeVoe(hide(video)))
        val pages = mapOf(
            "https://voe.example/e/1" to "<script>window.location.href = 'https://today.example/e/1';</script>",
            "https://today.example/e/1" to """<script type="application/json">["${hide(video)}"]</script>""",
        )
        val http = Http { url, _, _ -> pages.getValue(url) }
        assertEquals(
            Stream("https://cdn.example/master.m3u8?t=1", "https://today.example/e/1"),
            Provider.VOE.findStream("https://voe.example/e/1", "https://site/", http),
        )
        assertNull(Provider.VOE.findStream("https://x", "https://site/") { _, _, _ -> "<script type=\"application/json\">[\"???\"]</script>" })
        val endless = Http { url, _, _ -> "window.location.href = '$url'" }
        assertNull(Provider.VOE.findStream("https://x", "https://site/", endless))
    }

    @Test
    fun `filemoon is asked for the video of its page`() {
        val http = object : Http {
            override fun request(url: String, referer: String, form: Map<String, String>?) = error("Not needed")
            override fun follow(url: String) = if (url == "https://go.example/?id=1") "https://moon.example/e/Ab1?x=2" else url
            override fun postJson(url: String, referer: String, body: String): String {
                assertEquals("https://moon.example/api/stream", url)
                return if (body == """{"filecode":"Ab1"}""") """{"streaming_url":"https://cdn.example/master.m3u8"}""" else "{}"
            }
        }
        val stream = Stream("https://cdn.example/master.m3u8", "https://moon.example/e/Ab1?x=2")
        assertEquals(stream, Provider.FILEMOON.findStream("https://go.example/?id=1", "https://site/", http))
        assertNull(Provider.FILEMOON.findStream("https://moon.example/e/other", "https://site/", http))
        assertNull(Provider.FILEMOON.findStream("https://moon.example/gone", "https://site/", http))
    }
}
