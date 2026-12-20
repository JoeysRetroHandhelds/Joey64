package com.joeysretro.joey64.video

import com.joeysretro.joey64.GpuRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The second-driver warm-up (CX-1220-006): which games it is for, and which warm-up a game start waits for. */
class PipelineWarmupSecondTest {
    private val snapUsa = "fc3c9329b7cdd67cf7650abf63b9a580"
    private val other = "0123456789abcdef0123456789abcdef"

    @Test fun onlyRuleGamesAreListed() =
        assertEquals(listOf(snapUsa), GpuRules.ruleGames(listOf(other, snapUsa.uppercase(), snapUsa)))

    @Test fun aLibraryWithoutRuleGamesHasNone() = assertTrue(GpuRules.ruleGames(listOf(other)).isEmpty())

    @Test fun snapRunsTheSystemDriverOnTheG615Only() {
        assertEquals(GpuRules.Driver.SYSTEM, GpuRules.gameDriverByKey(snapUsa, "mali615"))
        assertNull(GpuRules.gameDriverByKey(snapUsa, "adreno830"))
        assertNull(GpuRules.gameDriverByKey(snapUsa, null))
        assertNull(GpuRules.gameDriverByKey(other, "mali615"))
    }

    // A game with no rule waits for the main warm-up and never for the second
    @Test fun otherGamesWaitOnlyForTheMain() {
        assertTrue(PipelineWarmup.waitFor(same = true, ruleDriver = null, second = false, driver = "malisx2"))
        assertFalse(PipelineWarmup.waitFor(same = true, ruleDriver = null, second = true, driver = "system"))
    }

    // A rule game waits for the second warm-up building its driver, never for the main one (the wrong driver's cache)
    @Test fun ruleGameWaitsOnlyForItsDriver() {
        assertFalse(PipelineWarmup.waitFor(same = true, ruleDriver = "system", second = false, driver = "malisx2"))
        assertTrue(PipelineWarmup.waitFor(same = true, ruleDriver = "system", second = true, driver = "system"))
        assertFalse(PipelineWarmup.waitFor(same = true, ruleDriver = "system", second = true, driver = "malisx2"))
    }

    // A start whose own settings differ from Global's waits for neither
    @Test fun anotherSetupWaitsForNeither() {
        assertFalse(PipelineWarmup.waitFor(same = false, ruleDriver = null, second = false, driver = "malisx2"))
        assertFalse(PipelineWarmup.waitFor(same = false, ruleDriver = "system", second = true, driver = "system"))
    }
}
