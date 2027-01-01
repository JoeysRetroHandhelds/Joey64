package com.joeysretro.joey64.companion

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FestivalStallTest {
    private val resources = JSONArray("[19,0,35,19]")
    private fun matches(scene: Int, bank: Int, hero: Int) = FestivalStall.matches(
        resources,mapOf("scene" to scene, "bank" to bank, "hero" to hero))

    @Test fun roomsCanShareAResourceAndEachHeroHasAPortrait() {
        for (hero in 0..3) {
            assertTrue(matches(0,19,hero))
            assertTrue(matches(3,19,hero))
        }
        assertEquals(4,(0..3).map(FestivalStall::portrait).distinct().size)
    }

    @Test fun skipsEmptyEntriesTransitionsAndAbsentPlayers() {
        assertFalse(matches(1,0,0))
        assertFalse(matches(2,19,0))
        assertFalse(matches(4,35,0))
        assertFalse(matches(0,19,255))
    }
}
