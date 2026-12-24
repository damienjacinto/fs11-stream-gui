package io.github.damienjacinto.fs11

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioTest {
    // Names and languages as found on the site
    private val both = listOf(AudioTrack("VO", "en", true), AudioTrack("VF", "fr", true))
    private val polish = listOf(AudioTrack("VFF : French", "fr", true), AudioTrack("Audio 2", "pl", false))
    private val frenchFilm = listOf(AudioTrack("[Original]", "fr", true))
    private val unknown = listOf(AudioTrack("Audio 1", "und", true))

    @Test
    fun `the sound chosen is found by language or name`() {
        assertEquals(1, chooseTrack(both, Audio.FRENCH))
        assertEquals(0, chooseTrack(both, Audio.ORIGINAL))
        assertEquals(1, chooseTrack(polish, Audio.ORIGINAL))
        assertEquals(0, chooseTrack(frenchFilm, Audio.FRENCH))
        assertEquals(0, chooseTrack(frenchFilm, Audio.ORIGINAL))
        assertEquals(1, chooseTrack(listOf(AudioTrack("Audio 1", null, true), AudioTrack("Français", null, false)), Audio.FRENCH))
        // Of several, the one that the site prefers
        assertEquals(1, chooseTrack(listOf(AudioTrack("VFQ", "fr", false), AudioTrack("VFF", "fr", true)), Audio.FRENCH))
    }

    @Test
    fun `the default is kept when the sound chosen is missing`() {
        assertEquals(null, chooseTrack(both.take(1), Audio.FRENCH))
        assertEquals(null, chooseTrack(polish.take(1), Audio.ORIGINAL))
        assertEquals(null, chooseTrack(unknown, Audio.ORIGINAL))
        assertEquals(null, chooseTrack(emptyList(), Audio.FRENCH))
    }
}
