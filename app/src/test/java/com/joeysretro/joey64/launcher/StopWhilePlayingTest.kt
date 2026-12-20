package com.joeysretro.joey64.launcher

import com.joeysretro.joey64.launcher.GameStartFailed.Why
import org.junit.Assert.assertEquals
import org.junit.Test

class StopWhilePlayingTest {
    @Test fun noOutputIsStillLoading() = assertEquals(Why.Stopped, GameStartFailed.stopped(0, 0))
    @Test fun oldOutputDoesNotCount() = assertEquals(Why.Stopped, GameStartFailed.stopped(300, 300))
    @Test fun newOutputCounts() = assertEquals(Why.Playing, GameStartFailed.stopped(300, 301))
    @Test fun resetDoesNotImplyPlay() = assertEquals(Why.Stopped, GameStartFailed.stopped(300, 0))
}
