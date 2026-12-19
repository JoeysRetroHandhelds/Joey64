package com.joeysretro.joey64.launcher.boxart

import org.junit.Assert.assertEquals
import org.junit.Test

class CoverRunTest {
    @Test fun ownCoversCannotHideBusyOnTheOnlyLookup() {
        val run = BoxArt.CoverRun(ours = 3, total = 1)
        run.busyAt(0)
        assertEquals(1, run.remaining)
        assertEquals(BoxArt.Outcome.Done(3, 0, 0, busy = true), run.done())
    }

    @Test fun busyIncludesCurrentAndAllUnattemptedLookups() {
        val run = BoxArt.CoverRun(ours = 2, total = 5)
        run.downloaded++
        run.none++
        run.failed++
        run.busyAt(3)
        assertEquals(2, run.remaining)
        assertEquals(BoxArt.Outcome.Done(3, 1, 1, busy = true), run.done())
    }

    @Test fun noScraperOrNoRemainingLookupsStillCountsOwnCovers() {
        for (n in listOf(0, 4))
            assertEquals(BoxArt.Outcome.Done(2, 0, 0), BoxArt.CoverRun(2, n).done())
    }
}
