package com.joeysretro.joey64.video

import com.joeysretro.joey64.video.PipelineWarmup.KickStep
import org.junit.Assert.assertEquals
import org.junit.Test

/** A kicked warm-up with no progress line yet: asked again while it has no process, then given up. */
class PipelineWarmupKickTest {
    private fun step(ms: Long, up: Boolean, retries: Int) = PipelineWarmup.kickStep(ms, up, retries, 5_000)

    @Test fun aProcessThatIsUpIsWaitedFor() {
        assertEquals(KickStep.WAIT, step(0, true, 0))
        assertEquals(KickStep.WAIT, step(4_999, true, 0))
        assertEquals(KickStep.LATE, step(5_000, true, 0))
    }

    @Test fun noProcessIsAskedAgainThenRefused() {
        assertEquals(KickStep.WAIT, step(499, false, 0))
        assertEquals(KickStep.RETRY, step(500, false, 0))
        assertEquals(KickStep.WAIT, step(600, false, 1))
        assertEquals(KickStep.RETRY, step(1_000, false, 1))
        assertEquals(KickStep.RETRY, step(1_500, false, 2))
        assertEquals(KickStep.WAIT, step(2_000, false, 3))
        assertEquals(KickStep.REFUSED, step(2_500, false, 3))
        assertEquals(KickStep.REFUSED, step(6_000, false, 0))
    }
}
