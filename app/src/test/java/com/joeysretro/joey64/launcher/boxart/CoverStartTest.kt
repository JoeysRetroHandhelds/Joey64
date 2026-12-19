package com.joeysretro.joey64.launcher.boxart

import org.junit.Assert.*
import org.junit.Test

class CoverStartTest {
    @Test fun localCoversThenBusyBlocksTheAutomaticScanPathUntilDeadline() {
        val run = BoxArt.CoverRun(3,1)
        run.busyAt(0)
        val deadline = if (run.done().busy) 100L + 30 * 60_000 else 0L
        assertFalse(coverStartAllowed(true,deadline - 1,deadline,false))
        assertTrue(coverStartAllowed(true,deadline,deadline,false))
    }

    @Test fun manualScanCanRetryBeforeDeadline() {
        assertTrue(coverStartAllowed(false,1,100,false))
    }

    @Test fun concurrentResumeAndScanCannotStartTwoJobsAfterSettingsRead() {
        for (auto in listOf(true,false)) assertFalse(coverStartAllowed(auto,1,0,true))
    }

    @Test fun finishedJobAllowsResumeAfterDeadline() {
        assertTrue(coverStartAllowed(true,101,100,false))
    }
}
