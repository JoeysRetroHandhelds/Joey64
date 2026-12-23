package com.joeysretro.joey64.video

import org.junit.Assert.*
import org.junit.Test

class TexRepackTest {
    private val gone: (Int) -> Boolean = { false }
    private val clean: (Int) -> Boolean = { false }

    @Test fun cutShortIsTriedAgainThenGivenUp() {
        var marker: String? = null
        for (n in 1..TexRepack.TRIES) {
            assertFalse("try $n is due", TexRepack.settled(marker))
            marker = TexRepack.trying(marker, 100 + n)
            assertEquals("trying $n ${100 + n}", marker)
            assertTrue("none is due while try $n runs", TexRepack.settled(marker))
            marker = TexRepack.after(marker, gone, clean)
        }
        assertEquals(TexRepack.CUT_SHORT, marker)
        assertTrue(TexRepack.settled(marker))
        assertNull(TexRepack.after(marker, gone, clean))
    }

    @Test fun crashIsNotTriedAgain() {
        val asked = mutableListOf<Int>()
        val m = TexRepack.after("trying 1 4242", gone) { asked.add(it); true }
        assertEquals(TexRepack.CRASHED, m)
        assertTrue(TexRepack.settled(m))
        assertEquals(listOf(4242), asked)
    }

    @Test fun runningPassIsLeftAlone() {
        assertNull(TexRepack.after("trying 1 4242", { it == 4242 }, { fail("not asked while it runs"); true }))
    }

    @Test fun markersFromBeforeTheCount() {
        assertEquals("again 1", TexRepack.after("trying", { fail("no process is named"); true }, { fail("no process is named"); true }))
        assertFalse(TexRepack.settled("kept: crashed"))
        assertEquals("trying 2 7", TexRepack.trying("kept: crashed", 7))
    }

    @Test fun finishedPassesStaySettled() {
        for (m in listOf("lz4 15864", "kept: not made", "kept: no call in this core", "")) {
            assertTrue(m, TexRepack.settled(m))
            assertNull(m, TexRepack.after(m, gone, clean))
        }
        assertFalse(TexRepack.settled(null))
        assertNull(TexRepack.after(null, gone, clean))
    }
}
