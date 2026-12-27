package com.joeysretro.joey64.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResNoteTest {
    private val mb = 1024L * 1024

    @Test fun twoGbGetsTheMemoryNote() {
        assertTrue("Pocket Block", ResNote.lowRam(1934 * mb))
        assertFalse(ResNote.lowRam(4096 * mb))
        assertFalse("unknown memory", ResNote.lowRam(0))
        for (key in listOf("mali52", "adreno610", "adreno722", "adreno740", null))
            assertEquals("2 GB wins over the GPU: $key", ResNote.RAM, ResNote.text(1934 * mb, key))
        assertEquals(ResNote.RAM, ResNote.text(2200 * mb, null))
        assertNull(ResNote.text(2201 * mb, null))
        assertNull("memory not known", ResNote.text(0, null))
    }

    /** Every GPU's text (2026-12-27): the step is the first one with a game below 58 fps for 5 seconds. */
    @Test fun whichText() {
        fun of(key: String?) = ResNote.text(8000 * mb, key)
        for (key in listOf("adreno610", "adreno613")) assertEquals(key, ResNote.GPU1X, of(key))
        assertEquals("Flip", ResNote.GPU2X_MANY, of("mali52"))
        assertEquals("Duo", ResNote.GPU4X_FEW, of("adreno722"))
        val steps = mapOf("mali57" to "2.5", "adreno710" to "2.5", "adreno650" to "2.5", "mali615" to "5",
            "adreno830" to "8", "adreno840" to "8", "adreno850" to "8",
            // Not measured: the step they had
            "adreno609" to "2", "adreno612" to "2", "adreno619" to "2", "adreno690" to "2", "adreno720" to "2", "adreno729" to "2",
            "mali31" to "2", "mali51" to "2", "mali76" to "2", "mali78" to "2", "adreno730" to "4", "adreno732" to "4")
        for ((key, step) in steps) assertEquals(key, ResNote.from(step), of(key))
        for (key in listOf("adreno735", "adreno740", "adreno750", "adreno825", "adreno0", "mali610", "other0", null))
            assertNull("$key", of(key))
    }

    /** Each first step is one Resolution has, and the string takes it as it is shown there. */
    @Test fun stepsAreOnOffer() {
        for (key in listOf("mali57", "adreno710", "adreno650", "mali615", "adreno830", "adreno840", "adreno850", "adreno619", "adreno730")) {
            val step = ResNote.slowFrom(key)
            assertNotNull(key, ResStep.ALL.firstOrNull { it.value == step })
            assertEquals(key, "${step}x", ResNote.from(step!!).words { _, args -> args.single().toString() })
        }
        assertEquals("a text without a step takes nothing", 0, ResNote.RAM.words { _, args -> args.size.toString() }.toInt())
    }

    // Run-ahead's note goes by its own list: the slower chips and 2 GB, whatever Resolution's note says.
    @Test fun runAheadNote() {
        for (key in listOf("adreno610", "adreno613", "adreno619", "adreno650", "adreno710", "adreno720", "adreno722", "mali52", "mali57", "mali76", "mali78"))
            assertEquals(key, ResNote.RUN_AHEAD, ResNote.runAhead(8000 * mb, key))
        for (key in listOf("adreno730", "adreno735", "adreno740", "adreno830", "adreno840", "adreno850", "mali610", "mali615", "adreno0", "other0", null))
            assertNull("$key", ResNote.runAhead(8000 * mb, key))
        assertEquals("2 GB", ResNote.RUN_AHEAD, ResNote.runAhead(1934 * mb, "adreno740"))
        assertNull("memory not known", ResNote.runAhead(0, null))
    }
}
