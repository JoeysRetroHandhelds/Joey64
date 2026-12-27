package com.joeysretro.joey64.launcher.controls

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PadCaptureTest {
    /** Two controllers hold the same button as a popup closes: one letting go says nothing about the other. */
    @Test fun aHeldButtonIsItsControllersOwn() {
        val a = 96
        PadCapture.swallow(5, a); PadCapture.swallow(6, a)
        assertTrue(PadCapture.swallowRelease(6, a, up = true, repeat = false))
        assertTrue("the other's repeat", PadCapture.swallowRelease(5, a, up = false, repeat = true))
        assertTrue("and its release", PadCapture.swallowRelease(5, a, up = true, repeat = false))
        assertFalse(PadCapture.swallowRelease(5, a, up = true, repeat = false))
    }

    @Test fun aNewPressIsTheNextWindows() {
        PadCapture.swallow(5, 97)
        assertFalse("another controller's press", PadCapture.swallowRelease(7, 97, up = false, repeat = false))
        assertTrue(PadCapture.swallowRelease(5, 97, up = false, repeat = true))
        assertFalse(PadCapture.swallowRelease(5, 97, up = false, repeat = false))
        assertFalse(PadCapture.swallowRelease(5, 97, up = true, repeat = false))
    }
}
