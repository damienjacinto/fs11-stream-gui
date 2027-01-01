package io.github.damienjacinto.fs11

import org.junit.Assert.assertEquals
import org.junit.Test

class ParentalTest {
    @Test
    fun `five wrong tries make one wait a minute`() {
        val now = 1_000_000L
        var tries = Tries()
        repeat(4) { tries = tries.after(isRight = false, now) }
        assertEquals(0, tries.waitLeft(now))
        assertEquals(Tries(), tries.after(isRight = true, now))
        tries = tries.after(isRight = false, now)
        assertEquals(60_000, tries.waitLeft(now))
        assertEquals(1, tries.waitLeft(now + 59_999))
        assertEquals(0, tries.waitLeft(now + 60_000))
        // Even if the clock went back
        assertEquals(60_000, tries.waitLeft(0))
        assertEquals(1, tries.after(isRight = false, now + 60_000).wrong)
    }

    @Test
    fun `answers do not depend on capitals, accents or spaces`() {
        assertEquals("clio bleue ete", simplifyAnswer("  CLIO  Bleue Été "))
        assertEquals("", simplifyAnswer("  "))
    }
}
