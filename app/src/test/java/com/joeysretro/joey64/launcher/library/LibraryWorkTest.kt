package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LibraryWorkTest {
    private val p = Progress(12, 80, 0)
    private val q = Progress(3, 9, 0)

    @Test fun readingShowsAfterASecondAndBoxArtKeepsTheLineUntilThen() {
        assertNull(LibraryWork.of(p, false, null, null))
        assertEquals(LibraryWork.Running(R.string.library_getting_box_art, q), LibraryWork.of(p, false, q, null))
        assertEquals(LibraryWork.Running(R.string.library_reading, p), LibraryWork.of(p, true, q, ArtPause.Offline))
        assertNull(LibraryWork.of(null, false, null, null))
    }

    @Test fun aPauseSaysWhy() {
        assertEquals(LibraryWork.Paused(ArtPause.Offline), LibraryWork.of(null, false, q, ArtPause.Offline))
        assertEquals(LibraryWork.Paused(ArtPause.Busy), LibraryWork.of(null, false, null, ArtPause.Busy))
        assertEquals(LibraryWork.Running(R.string.library_getting_box_art, q), LibraryWork.of(null, false, q, ArtPause.Busy))
        assertEquals(LibraryWork.Paused(ArtPause.Limited), LibraryWork.of(null, false, null, ArtPause.Limited))
        assertEquals(LibraryWork.Running(R.string.library_getting_box_art, q), LibraryWork.of(null, false, q, ArtPause.Limited))
    }

    @Test fun theLongestThatFits() {
        val w = listOf(WorkForm.Full to 380, WorkForm.Count to 283, WorkForm.ShortBar to 223, WorkForm.BarOnly to 91)
        assertEquals(listOf(WorkForm.Full, WorkForm.Count, WorkForm.ShortBar, WorkForm.BarOnly, WorkForm.Ring),
            listOf(380, 379, 282, 91, 90).map { WorkForm.fitting(it, w) })
        assertEquals(WorkForm.Ring, WorkForm.fitting(10, listOf(WorkForm.Full to 400, WorkForm.Count to 230)))
    }

    @Test fun chipsMakeWayALittle() {
        assertEquals(listOf(100, 90), trimmed(listOf(100, 90), 0, 12))
        assertEquals(listOf(95, 85, 35), trimmed(listOf(100, 90, 40), 13, 12))
        assertEquals(listOf(88, 78), trimmed(listOf(100, 90), 90, 12))
    }
}
