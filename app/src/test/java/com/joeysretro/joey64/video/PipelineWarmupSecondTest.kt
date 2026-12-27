package com.joeysretro.joey64.video

import com.joeysretro.joey64.GpuRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.joeysretro.joey64.video.PipelineWarmup.CheckpointStep as S

/** The second-driver warm-up (CX-1220-006): which games it is for, and which warm-up a game start waits for. */
class PipelineWarmupSecondTest {
    private val snapUsa = "fc3c9329b7cdd67cf7650abf63b9a580"
    private val other = "0123456789abcdef0123456789abcdef"
    // a made-up rule: the app's own list may be empty
    private val rules = mapOf(snapUsa to listOf(Triple("mali615", GpuRules.Driver.SYSTEM, "test")))

    @Test fun onlyRuleGamesAreListed() =
        assertEquals(listOf(snapUsa), GpuRules.ruleGames(listOf(other, snapUsa.uppercase(), snapUsa), rules))

    @Test fun aLibraryWithoutRuleGamesHasNone() = assertTrue(GpuRules.ruleGames(listOf(other), rules).isEmpty())

    @Test fun aRuleHoldsForItsGpuOnly() {
        assertEquals(GpuRules.Driver.SYSTEM, GpuRules.gameDriverByKey(snapUsa, "mali615", rules))
        assertNull(GpuRules.gameDriverByKey(snapUsa, "adreno830", rules))
        assertNull(GpuRules.gameDriverByKey(snapUsa, null, rules))
        assertNull(GpuRules.gameDriverByKey(other, "mali615", rules))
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

    // CX-1220-012: the watcher of a warm-up asked to stop for another setup's start

    @Test fun checkpointInTimeIsTheEnd() {
        assertEquals(S.WAIT, PipelineWarmup.checkpointStep(300, alive = true, stoppedAt = -1))
        assertEquals(S.ENDED, PipelineWarmup.checkpointStep(303, alive = false, stoppedAt = -1))
    }

    @Test fun noCheckpointInThreeSecondsIsStopped() {
        assertEquals(S.WAIT, PipelineWarmup.checkpointStep(PipelineWarmup.CHECKPOINT_GRACE_MS - 1, true, -1))
        assertEquals(S.STOP, PipelineWarmup.checkpointStep(PipelineWarmup.CHECKPOINT_GRACE_MS, true, -1))
    }

    @Test fun stillThereAfterTheStopIsKilled() {
        val at = PipelineWarmup.CHECKPOINT_GRACE_MS
        assertEquals(S.WAIT, PipelineWarmup.checkpointStep(at + PipelineWarmup.CHECKPOINT_KILL_MS - 1, true, at))
        assertEquals(S.KILL, PipelineWarmup.checkpointStep(at + PipelineWarmup.CHECKPOINT_KILL_MS, true, at))
        assertEquals(S.ENDED, PipelineWarmup.checkpointStep(at + 400, false, at))
    }

    // Bounded: walking the watcher at its 50 ms poll with a process that never ends kills it by 5 s, stopping once
    @Test fun neverEndingWarmUpIsKilledBy5s() {
        var stoppedAt = -1L; var stops = 0; var ms = 0L
        while (true) {
            when (PipelineWarmup.checkpointStep(ms, true, stoppedAt)) {
                S.STOP -> { stops++; stoppedAt = ms }
                S.KILL -> break
                else -> {}
            }
            ms += 50
            assertTrue(ms <= 6_000)
        }
        assertEquals(1, stops)
        assertEquals(PipelineWarmup.CHECKPOINT_GRACE_MS + PipelineWarmup.CHECKPOINT_KILL_MS, ms)
    }

    // First install: no game start has written the device pref yet, so the warm-up's family decides
    @Test fun firstInstallTakesTheWarmUpsFamily() {
        assertEquals("mali615", PipelineWarmup.ruleFamily(null, "mali615"))
        assertEquals("mali615", PipelineWarmup.ruleFamily("", "mali615"))
        assertEquals("adreno740", PipelineWarmup.ruleFamily("adreno740", "mali615"))
        assertNull(PipelineWarmup.ruleFamily(null, null))
        assertEquals(GpuRules.Driver.SYSTEM, GpuRules.gameDriverByKey(snapUsa, PipelineWarmup.ruleFamily(null, "mali615"), rules))
    }
}
