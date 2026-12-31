package com.joeysretro.joey64.launcher.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class TimeBarTest {
    @Test fun runsDownInFiveSeconds() {
        assertEquals(1f, timeLeft(0), 0f)
        assertEquals(.5f, timeLeft(2_500), .001f)
        assertEquals(.02f, timeLeft(4_900), .001f)
        assertEquals(0f, timeLeft(5_000), 0f)
        assertEquals(0f, timeLeft(60_000), 0f)
    }
}
