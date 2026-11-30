package com.joeysretro.joey64.controls

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerKeysTest {
    private val r2 = KeyEvent.KEYCODE_BUTTON_R2
    private val l2 = KeyEvent.KEYCODE_BUTTON_L2

    /** An axis-only pad (the Nova's): past halfway is a press, back under 0.3 a release, nothing in between. */
    @Test fun axisOnlyPadPressesAndReleases() {
        val t = TriggerKeys()
        assertEquals(emptyList<Pair<Int, Boolean>>(), t.axes(8, 0f, 0.3f))
        assertEquals(listOf(r2 to true), t.axes(8, 0f, 0.8f))
        assertTrue(t.heldByAxis(8, r2))
        assertEquals(emptyList<Pair<Int, Boolean>>(), t.axes(8, 0f, 0.4f))   // between: still held
        assertEquals(listOf(r2 to false), t.axes(8, 0f, 0.1f))
        assertFalse(t.heldByAxis(8, r2))
        assertEquals(listOf(l2 to true), t.axes(8, 1f, 0f))
    }

    /** A pad that sends the key too (Thor, Flip): its axis gives nothing, so a press isn't seen twice. */
    @Test fun padWithKeysIsLeftToItsKeys() {
        val t = TriggerKeys()
        t.key(5, r2)
        assertEquals(emptyList<Pair<Int, Boolean>>(), t.axes(5, 0f, 1f))
        // L2 on the same pad has sent no key yet: its axis still counts.
        assertEquals(listOf(l2 to true), t.axes(5, 1f, 1f))
    }

    /** A key arriving while the axis holds the trigger takes over: no release is given for the axis after. */
    @Test fun keyAfterAxisPressTakesOver() {
        val t = TriggerKeys()
        assertEquals(listOf(r2 to true), t.axes(3, 0f, 1f))
        assertTrue(t.key(3, r2))      // the axis had the press: the caller drops the key's press
        assertFalse(t.key(3, r2))     // later keys are ordinary
        assertFalse(t.heldByAxis(3, r2))
        assertEquals(emptyList<Pair<Int, Boolean>>(), t.axes(3, 0f, 0f))
    }

    @Test fun devicesAreApart() {
        val t = TriggerKeys()
        t.key(1, r2)
        assertEquals(listOf(r2 to true), t.axes(2, 0f, 1f))
    }
}
