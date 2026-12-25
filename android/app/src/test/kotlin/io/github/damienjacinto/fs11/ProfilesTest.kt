package io.github.damienjacinto.fs11

import org.junit.Assert.assertEquals
import org.junit.Test

class ProfilesTest {
    @Test
    fun `profiles are read back as they were saved`() {
        val profiles = listOf(Profile(1, "", ProfileIcon.FOX), Profile(3, "Zo\"é\" 🎬", ProfileIcon.OCTOPUS))
        assertEquals(profiles, readProfiles(writeProfiles(profiles)))
    }

    @Test
    fun `there is always a profile, the one with what was saved before`() {
        assertEquals(listOf(Profile.FIRST), readProfiles(null))
        assertEquals(listOf(Profile.FIRST), readProfiles("[]"))
    }

    @Test
    fun `an icon that no one has is suggested`() {
        assertEquals(ProfileIcon.PANDA, freeIcon(listOf(Profile(1, "", ProfileIcon.FOX), Profile(2, "", ProfileIcon.ROBOT))))
        assertEquals(ProfileIcon.FOX, freeIcon(ProfileIcon.entries.mapIndexed { index, icon -> Profile(index, "", icon) }))
    }

    @Test
    fun `names are short`() {
        assertEquals("Damien", cleanName("  Damien "))
        assertEquals(Profile.MAX_NAME, cleanName("a".repeat(50)).length)
    }
}
