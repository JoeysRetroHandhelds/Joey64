package com.joeysretro.joey64.video

import com.joeysretro.joey64.companion.GamePage
import org.junit.Assert.*
import org.junit.Test

class PortraitLayoutTest {
    @Test fun playerOneAtStartAndChangesWhileRunning() {
        val controls = PortraitLayout.Input()
        assertNull(controls.pad)
        val phone = mapOf(20 to 1, 11 to PortraitLayout.UNASSIGNED)
        assertNull(PortraitLayout.firstPad(phone, false))
        assertEquals(11, PortraitLayout.firstPad(phone, true))
        assertEquals(3, PortraitLayout.firstPad(phone + (3 to 0), true))
        assertNull(PortraitLayout.firstPad(mapOf(31 to -1), true))
        controls.connected(PortraitLayout.firstPad(mapOf(3 to 0), false))
        assertTrue(show(pad = controls.pad != null))
        assertFalse(show(pad = controls.pad != null, touch = true))
        controls.connected(null)
        assertFalse(show(pad = controls.pad != null))
        controls.connected(11)
        assertFalse(show(pad = controls.pad != null, width = 2400, height = 1080))
        assertTrue(show(pad = controls.pad != null))
        controls.touch()
        controls.connected(11)
        assertNull(controls.pad)
        controls.press(11)
        assertTrue(show(pad = controls.pad != null))
        controls.clear()
        assertNull(controls.pad)
    }

    @Test fun uprightPhoneAndNearSquareUseTheRenderedEdge() {
        // Display::fit with 4:3 or a flat title, then automatic widescreen.
        for ((w,h,edge,top) in listOf(
            listOf(1080,2400,337500,810), listOf(1080,2400,253334,608),
            listOf(1440,1560,692308,1080), listOf(1440,1560,519231,810)
        )) {
            assertTrue(show(width = w, height = h))
            assertEquals(PortraitLayout.Box(0, top, w, h - top),
                PortraitLayout.below(w, h, edge, 0, 0, 0))
        }
    }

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
