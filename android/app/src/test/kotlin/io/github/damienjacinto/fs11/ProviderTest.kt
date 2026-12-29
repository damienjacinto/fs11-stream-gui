package io.github.damienjacinto.fs11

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
}
