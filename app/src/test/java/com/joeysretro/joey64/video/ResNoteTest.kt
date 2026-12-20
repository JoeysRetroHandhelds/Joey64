package com.joeysretro.joey64.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResNoteTest {
    @org.junit.Test
    fun twoGbGetsTheMemoryNote() {
        val block = 1934L shl 20
        assertTrue("Pocket Block", ResNote.lowRam(block))
        assertFalse(ResNote.lowRam(4L shl 30))
        assertFalse("unknown memory", ResNote.lowRam(0))
        org.junit.Assert.assertEquals(ResNote.RAM, ResNote.text(block, "mali52"))
    }

    private val mb = 1024L * 1024

    @Test fun lowerTierGpus() {
        assertFalse("Duo: middle tier since 2026-12-09", ResNote.lowGpu("adreno722"))
        assertTrue(ResNote.lowGpu("adreno720"))
        assertTrue(ResNote.lowGpu("adreno650"))
        assertTrue("Flip", ResNote.lowGpu("mali52"))
        assertTrue(ResNote.lowGpu("mali57"))
        assertTrue("older Malis below the G610", ResNote.lowGpu("mali76"))
        assertTrue(ResNote.lowGpu("mali78"))
        assertFalse("Mali-G610", ResNote.lowGpu("mali610"))
        assertFalse("Thor / Odin 2 Portal", ResNote.lowGpu("adreno740"))
        assertFalse("Odin 3", ResNote.lowGpu("adreno830"))
        // The 8x note: the 830, 840 and 850 (2026-11-30), not an unmeasured 8xx.
        org.junit.Assert.assertEquals(ResNote.GPU8X_HEAVIER, ResNote.text(12L shl 30, "adreno830"))
        for (k in listOf("adreno840", "adreno850")) org.junit.Assert.assertEquals(k, ResNote.GPU8X_HEAVIER, ResNote.text(12L shl 30, k))
        org.junit.Assert.assertEquals(null, ResNote.text(12L shl 30, "adreno825"))
        assertFalse(ResNote.lowGpu("adreno730"))
        assertFalse("RG477M", ResNote.lowGpu("mali615"))
        assertFalse("model not known", ResNote.lowGpu("adreno0"))
        assertFalse(ResNote.lowGpu("other0"))
        assertFalse(ResNote.lowGpu(null))
    }

    @Test fun recommendNativeOnlyFor610And613() {
        for (key in listOf("adreno610", "adreno613")) {
            val note = ResNote.text(4000 * mb, key)
            assertEquals(key, ResNote.GPU1X, note)
            assertEquals(key, ResNote.RAM, ResNote.text(1934 * mb, key))
            assertEquals(key, ResNote.RUN_AHEAD, ResNote.runAhead(note, key))
            assertFalse(ResNote.sharpLink(note, "1", "original"))
        }
        for (key in listOf("adreno609", "adreno612", "adreno619", "adreno710", "mali52"))
            assertEquals(key, ResNote.GPU, ResNote.text(4000 * mb, key))
        assertNull(ResNote.text(4000 * mb, "mali610"))
    }

    @Test fun whichText() {
        assertEquals("Pocket Block", ResNote.RAM, ResNote.text(1934 * mb, "adreno740"))
        assertEquals("2 GB wins over the GPU", ResNote.RAM, ResNote.text(1934 * mb, "mali52"))
        assertEquals(ResNote.RAM, ResNote.text(2200 * mb, null))
        assertEquals("Duo", ResNote.GPU4X, ResNote.text(7600 * mb, "adreno722"))
        assertEquals("Duo's 2 GB rule still wins", ResNote.RAM, ResNote.text(1934 * mb, "adreno722"))
        assertEquals("Odin 2 Portal / Thor", ResNote.GPU4X, ResNote.text(11_000 * mb, "adreno740"))
        assertEquals("8 Gen 1", ResNote.GPU4X, ResNote.text(8_000 * mb, "adreno730"))
        assertNull("8 Gen 3 not measured", ResNote.text(12_000 * mb, "adreno750"))
        assertEquals("Odin 3", ResNote.GPU8X_HEAVIER, ResNote.text(12_000 * mb, "adreno830"))
        assertEquals("840 (2026-11-30)", ResNote.GPU8X_HEAVIER, ResNote.text(12_000 * mb, "adreno840"))
        assertFalse("no Sharp link with the 8x note", ResNote.sharpLink(ResNote.GPU8X_HEAVIER, "8", "original"))
        assertNull("no run-ahead note on the 830", ResNote.runAhead(ResNote.GPU8X_HEAVIER))
        assertEquals("2 GB wins over the 740", ResNote.RAM, ResNote.text(1934 * mb, "adreno740"))
        assertNull(ResNote.text(2201 * mb, null))
        assertNull("memory not known", ResNote.text(0, null))
    }

    @Test fun sharpLine() {
        assertTrue(ResNote.midGpu("adreno740"))
        assertTrue("Duo", ResNote.midGpu("adreno722"))
        assertFalse(ResNote.midGpu("adreno720"))
        assertFalse(ResNote.midGpu("mali52"))
        assertTrue("4x, Original", ResNote.sharpLink(ResNote.GPU4X, "4", "original"))
        assertTrue("2x, Original", ResNote.sharpLink(ResNote.GPU4X, "2", "original"))
        assertFalse("already 2x + Sharp", ResNote.sharpLink(ResNote.GPU4X, "2", "sharp"))
        assertFalse("the lower tier's note has none", ResNote.sharpLink(ResNote.GPU, "1", "original"))
        assertTrue("Duo", ResNote.sharpLink(ResNote.text(7600 * mb, "adreno722"), "4", "original"))
        assertFalse(ResNote.sharpLink(null, "4", "original"))
    }

    // Run-ahead's note: the lower tier and 2 GB only (approved runahead mockup screen 2).
    @Test fun runAheadNote() {
        assertEquals(ResNote.RUN_AHEAD, ResNote.runAhead(ResNote.GPU))
        assertEquals(ResNote.RUN_AHEAD, ResNote.runAhead(ResNote.RAM))
        assertNull(ResNote.runAhead(ResNote.GPU4X))
        assertNull(ResNote.runAhead(null))
        // The Duo left the lower tier but keeps run-ahead's note; the rest of the middle tier doesn't get it
        assertEquals(ResNote.RUN_AHEAD, ResNote.runAhead(ResNote.text(7600 * mb, "adreno722"), "adreno722"))
        assertNull(ResNote.runAhead(ResNote.GPU4X, "adreno740"))
        assertNull(ResNote.runAhead(ResNote.GPU8X_HEAVIER, "adreno830"))
        assertEquals(ResNote.RUN_AHEAD, ResNote.runAhead(ResNote.GPU, "mali52"))
    }
}
