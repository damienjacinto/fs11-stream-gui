package io.github.damienjacinto.fs11

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressTest {
    @Test
    fun `only a video that is neither just started nor finished is resumed`() {
        val minute = 60_000L
        assertFalse(isUnfinished(0, 100 * minute))
        assertFalse(isUnfinished(minute - 1, 100 * minute))
        assertTrue(isUnfinished(minute, 100 * minute))
        assertTrue(isUnfinished(94 * minute, 100 * minute))
        assertFalse(isUnfinished(95 * minute, 100 * minute))
    }

    @Test
    fun `a video is seen from its credits`() {
        assertFalse(isFinished(0, 100))
        assertFalse(isFinished(94, 100))
        assertTrue(isFinished(95, 100))
        assertTrue(isFinished(100, 100))
    }
}
