package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.video.VideoKey
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DriverConfirmTest {
    @Test fun asksOnlyWhenLeavingAutoOrParallel() {
        assertTrue(DriverConfirm.asks(VideoKey.Driver, "armsx2", "auto"))
        assertTrue(DriverConfirm.asks(VideoKey.Driver, "system", "turnip"))
        assertFalse(DriverConfirm.asks(VideoKey.Driver, "auto", "armsx2"))     // back to Auto never asks
        assertFalse(DriverConfirm.asks(VideoKey.Driver, "armsx2", "armsx2"))   // already picked
        assertTrue(DriverConfirm.asks(VideoKey.Renderer, "gliden64", "auto"))
        assertFalse(DriverConfirm.asks(VideoKey.Renderer, "parallel", "auto"))
        assertFalse(DriverConfirm.asks(VideoKey.Renderer, "auto", "gliden64"))
        assertFalse(DriverConfirm.asks(VideoKey.Pacing, "steady", "auto"))
    }
}
