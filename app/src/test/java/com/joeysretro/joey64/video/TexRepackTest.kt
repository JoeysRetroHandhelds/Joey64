package com.joeysretro.joey64.video

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class TexRepackTest {
    private val gone: (Int) -> Boolean = { false }
    private val clean: (Int) -> Boolean = { false }
    private val nothing: () -> Long = { 0L }

    @Test fun cutShortWithoutGettingFurtherIsGivenUp() {
        var marker: String? = null
        for (n in 1..TexRepack.TRIES) {
            assertFalse("try $n is due", TexRepack.settled(marker))
            marker = TexRepack.trying(marker, 100 + n, 0)
            assertEquals("trying $n ${100 + n} 0", marker)
            assertTrue("none is due while try $n runs", TexRepack.settled(marker))
            marker = TexRepack.after(marker, gone, clean, nothing)
        }
        assertEquals(TexRepack.CUT_SHORT, marker)
        assertTrue(TexRepack.settled(marker))
        assertNull(TexRepack.after(marker, gone, clean, nothing))
    }

    @Test fun crashIsNotTriedAgain() {
        val asked = mutableListOf<Int>()
        val m = TexRepack.after("trying 1 4242 0", gone, { asked.add(it); true }) { 900L }
        assertEquals(TexRepack.CRASHED, m)
        assertTrue(TexRepack.settled(m))
        assertEquals(listOf(4242), asked)
    }

    @Test fun runningPassIsLeftAlone() {
        assertNull(TexRepack.after("trying 1 4242 0", { it == 4242 }, { fail("not asked while it runs"); true }, { fail("not read while it runs"); 0L }))
    }

    @Test fun markersFromBeforeTheCount() {
        assertEquals("again 1", TexRepack.after("trying", { fail("no process is named"); true }, { fail("no process is named"); true }, nothing))
        assertFalse(TexRepack.settled("kept: crashed"))
        assertEquals("trying 2 7 0", TexRepack.trying("kept: crashed", 7, 0))
        assertEquals("trying 2 7 0", TexRepack.trying("again 1", 7, 0))
        assertEquals("again 1", TexRepack.after("trying 1 4242", gone, clean, nothing))
    }

    @Test fun finishedPassesStaySettled() {
        for (m in listOf("lz4 15864", "kept: not made", "kept: no call in this core", "")) {
            assertTrue(m, TexRepack.settled(m))
            assertNull(m, TexRepack.after(m, gone, clean, nothing))
        }
        assertFalse(TexRepack.settled(null))
        assertNull(TexRepack.after(null, gone, clean, nothing))
    }

    @Test fun everySavePointStartsTheCountAgain() {
        var marker: String? = null
        var saved = 0L
        for (n in 1..10) { // cut short ten times, each a little further
            marker = TexRepack.trying(marker, n, saved)
            assertEquals("trying 1 $n $saved", marker)
            saved += 32L shl 20
            marker = TexRepack.after(marker, gone, clean) { saved }
            assertEquals("again 0", marker)
            assertFalse(TexRepack.settled(marker))
        }
        for (n in 1..TexRepack.TRIES) { // then three times no further
            assertFalse(TexRepack.settled(marker))
            marker = TexRepack.after(TexRepack.trying(marker, n, saved), gone, clean) { saved }
        }
        assertEquals(TexRepack.CUT_SHORT, marker)
    }

    @Test fun aCopyStartedOverHasNotGotFurther() {
        assertEquals("again 1", TexRepack.after("trying 1 5 9000", gone, clean) { 4000L })
        assertEquals("again 1", TexRepack.after("trying 1 5 9000", gone, clean, nothing))
    }

    @Test fun savedBytesFromTheCoresNote() {
        val note = "J64R 1 11000 563000000 1766480000000000000 00112233445566ff 4100 33554500 0123456789abcdef fedcba9876543210\n"
        assertEquals(33554500L, TexRepack.savedBytes(note))
        for (bad in listOf("", "J64R", note.dropLast(20), note.replace("J64R", "J64S"), note.replace("33554500", "x"), note.replace("33554500", "-5")))
            assertEquals(bad, 0L, TexRepack.savedBytes(bad))
        assertEquals(0L, TexRepack.savedBytes(File("no/such/file.lz4note")))
    }

    @Test fun thePartsBesideThePack() {
        val hts = File("conv/1-A/PAPER MARIO_HIRESTEXTURES.hts")
        assertEquals("PAPER MARIO", TexRepack.copyOf(hts).name.removeSuffix(".lz4tmp"))
        assertEquals("PAPER MARIO", TexRepack.noteOf(hts).name.removeSuffix(".lz4note"))
        for (f in listOf(TexRepack.copyOf(hts), TexRepack.noteOf(hts), File(TexRepack.noteOf(hts).path + ".part"))) assertTrue(f.name, TexRepack.isPart(f))
        for (f in listOf(hts, File("conv/1-A/lz4"), File("conv/1-A/copied"))) assertFalse(f.name, TexRepack.isPart(f))
    }

    @Test fun roomCountsWhatTheUnfinishedCopyHolds() {
        assertEquals(563L, TexRepack.room(563, 0))
        assertEquals(163L, TexRepack.room(563, 400))
        assertEquals(1L, TexRepack.room(563, 600)) // more than the pack: the reserve is still asked for
    }
}
