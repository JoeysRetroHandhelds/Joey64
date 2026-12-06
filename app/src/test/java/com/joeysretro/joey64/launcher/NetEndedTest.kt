package com.joeysretro.joey64.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class NetEndedTest {
    // coreShutDown's netplay codes to what the library says (Joey 2026-11-12: 8 = the host closed the room).
    @Test fun codes() {
        assertEquals(GameStartFailed.Need.NetLost, GameStartFailed.needOf(3))
        assertEquals(GameStartFailed.Need.NetUnreachable, GameStartFailed.needOf(4))
        assertEquals(GameStartFailed.Need.NetTurnedDown, GameStartFailed.needOf(5))
        assertEquals(GameStartFailed.Need.NetMismatch, GameStartFailed.needOf(6))
        assertEquals(GameStartFailed.Need.NetHostClosed, GameStartFailed.needOf(8))
    }

    // Game won't start's Details › What happened, from strings.xml.
    @Test fun whyWords() {
        val w = com.joeysretro.joey64.TestWords
        assertEquals("Joey64 couldn't read an N64 game in the file.", w.get(GameStartFailed.Why.Unreadable.text))
        assertEquals("The emulator couldn't load it.", w.get(GameStartFailed.Why.Refused.text))
        assertEquals("The emulator stopped while loading it.", w.get(GameStartFailed.Why.Stopped.text))
    }
}
