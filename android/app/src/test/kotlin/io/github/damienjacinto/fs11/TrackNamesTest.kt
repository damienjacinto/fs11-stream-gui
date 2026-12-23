package io.github.damienjacinto.fs11

import org.junit.Assert.assertEquals
import org.junit.Test

class TrackNamesTest {
    @Test
    fun `tracks with the same name are numbered`() {
        assertEquals(
            listOf("Francais", "Francais (2)", "English", "", "Francais (3)", ""),
            numberDuplicates(listOf("Francais", "Francais", "English", "", "Francais", "")),
        )
    }
}
