package io.github.damienjacinto.fs11

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class DomainTest {
    @Test
    fun `domains are read from addresses and names`() {
        assertEquals("fs11.site", parseDomain("https://fs11.site"))
        assertEquals("fs12.example", parseDomain(" HTTP://FS12.example/path?x=1 "))
        assertEquals("www.fs11.site", parseDomain("www.fs11.site"))
    }

    @Test
    fun `anything else is refused`() {
        for (text in listOf("", "fs11", "127.0.0.1", "javascript:alert(1)", "a b.site", "https://", "-")) {
            assertNull(text, parseDomain(text))
        }
    }

    @Test
    fun `the announced domain is the main link`() {
        val page = """<a href="https://old.site">Old</a><a href="https://fs12.site" class="x" id="mainUrl">fs12.site</a>"""
        assertEquals("fs12.site", fetchDomain(SiteSource.STREAM) { _, _, _ -> page })
        assertThrows(IOException::class.java) { fetchDomain(SiteSource.STREAM) { _, _, _ -> "<html></html>" } }
    }

    @Test
    fun `the anime site is where its general address leads`() {
        val http = object : Http {
            override fun request(url: String, referer: String, form: Map<String, String>?) = error("Not needed")
            override fun follow(url: String) = if (url == SiteSource.ANIME.source) "https://w17.example.net/" else url
        }
        assertEquals("w17.example.net", fetchDomain(SiteSource.ANIME, http))
    }
}
