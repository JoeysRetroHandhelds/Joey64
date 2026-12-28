package com.joeysretro.joey64.video

import com.joeysretro.joey64.companion.GamePage
import org.junit.Assert.*
import org.junit.Test

class PortraitLayoutTest {
    private fun show(on: Boolean = true, pad: Boolean = true, touch: Boolean = false,
                     single: Boolean = true, front: Boolean = true, started: Boolean = true,
                     leaving: Boolean = false, width: Int = 1080, height: Int = 2400) =
        PortraitLayout.wanted(on, pad, touch, single, front, started, leaving, width, height)

    @Test fun offByDefaultAndGlobal() {
        assertEquals("off", VideoKey.PortraitPage.default)
        assertTrue(VideoKey.PortraitPage in VideoKey.ALL_GAMES)
        assertFalse(show(on = false))
        assertFalse(show(pad = false))
        assertFalse(show(touch = true))
        assertTrue(show())
    }

    @Test fun turnSplitFoldResumeAndQuit() {
        assertFalse(show(width = 2400, height = 1080))
        assertFalse(show(width = 700, height = 700))
        assertFalse(show(width = 0))
        assertTrue(show(width = 700, height = 951))
        assertTrue(show(width = 1800, height = 2100))
        assertFalse(show(front = false))
        assertTrue(show(front = true))
        assertFalse(show(started = false))
        assertFalse(show(leaving = true))
    }

    @Test fun requiresSoloCartridgeInCasual() {
        assertTrue(GamePage.may(true,true,false,false,false))
        assertFalse(GamePage.may(true,true,true,false,false))
        assertFalse(GamePage.may(true,true,false,true,false))
        assertFalse(GamePage.may(true,true,false,false,true))
    }

    @Test fun otherDisplayTakesPriorityUntilReleased() {
        assertTrue(show())
        assertFalse(show(single = false))
        assertFalse(show(single = false, front = false))
        assertFalse(show(single = true, pad = false))
        assertTrue(show(single = true))
    }

    @Test fun exactRenderedBottomAndInsets() {
        assertEquals(PortraitLayout.Box(0,900,1080,1440), PortraitLayout.below(1080,2400,375000,0,0,60))
        assertEquals(PortraitLayout.Box(0,698,1080,1642), PortraitLayout.below(1080,2400,290834,0,0,60))
        assertEquals(PortraitLayout.Box(12,1414,1780,638), PortraitLayout.below(1800,2100,673334,12,8,48))
        assertEquals(PortraitLayout.Box(0,900,1200,984), PortraitLayout.below(1200,1920,468750,0,0,36))
        assertEquals(PortraitLayout.Box(0,1152,1536,848), PortraitLayout.below(1536,2048,562500,0,0,48))
    }

    @Test fun invalidBoundsAndNoFrame() {
        for (edge in listOf(-1,0,1000000,Int.MAX_VALUE))
            assertNull(PortraitLayout.below(1080,2400,edge,0,0,60))
        assertNull(PortraitLayout.below(1080,2400,990000,0,0,60))
        assertNull(PortraitLayout.below(1080,2400,375000,100,980,60))
        assertNull(PortraitLayout.below(2400,1080,375000,0,0,60))
    }
}
