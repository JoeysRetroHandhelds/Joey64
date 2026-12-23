package com.joeysretro.joey64.launcher.components

import org.junit.Assert.*
import org.junit.Test

class RowSeekTest {
    @Test fun refusalAndDetachedRowsStayPendingUntilSuccess() {
        val s = RowSeek()
        s.seek("Rumble")
        assertFalse(s.tryFocus("Rumble") { false })
        assertFalse(s.tryFocus("Rumble") { throw IllegalStateException("detached") })
        assertNull(s.lit)
        assertEquals("Rumble", s.label)
        assertTrue(s.tryFocus("Rumble") { true })
        assertEquals("Rumble", s.lit)
        assertNull(s.label)
    }

    @Test fun alternateLabelConsumesExactlyOnce() {
        val s = RowSeek()
        s.seek("60 fps", listOf("50 fps"))
        assertTrue(s.tryFocus("50 fps") { true })
        assertFalse(s.tryFocus("60 fps") { throw AssertionError("already landed") })
        assertEquals("50 fps", s.lit)
    }

    @Test fun settledLandingIsNotPendingUntilArmedAgain() {
        val l = FocusLanding()
        assertTrue(l.pending)
        l.settle()
        assertFalse(l.pending)
        l.arm()
        assertTrue(l.pending)
        l.arm()
        l.settle()
        assertFalse(l.pending)
    }

    @Test fun newSearchWinsDuringFocus() {
        val s = RowSeek()
        s.seek("Pak")
        assertFalse(s.tryFocus("Pak") { s.seek("Dead zone"); true })
        assertEquals("Dead zone", s.label)
        assertNull(s.lit)
        var called = false
        assertFalse(s.tryFocus("Pak") { called = true; true })
        assertFalse(called)
    }
}
