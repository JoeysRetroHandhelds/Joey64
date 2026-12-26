package com.joeysretro.joey64.controls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** How the two fast-forward buttons work together. */
class FastForwardStateTest {
    private val s = FastForwardState()

    @Test fun heldWhileTheGameRunsNormally() {
        s.holdKey(true); assertTrue(s.on)
        s.holdKey(false); assertFalse(s.on)
    }

    @Test fun heldWhileSwitchedOnChangesNothing() {
        s.toggle(); s.holdKey(true); assertTrue(s.on)
        s.holdKey(false); assertTrue(s.on)
        s.toggle(); assertFalse(s.on)
    }

    @Test fun switchedOnWhileHoldingStaysOn() {
        s.holdKey(true); s.toggle(); assertTrue(s.on)
        s.holdKey(false); assertTrue(s.on)
    }

    @Test fun holdModeAndTheHoldButtonEachKeepItOn() {
        s.modeKey(true); assertTrue(s.byTrigger)
        s.holdKey(true); assertFalse(s.byTrigger) // the full speed, not the trigger's
        s.modeKey(false); assertTrue(s.on)
        s.holdKey(false); assertFalse(s.on)
    }

    @Test fun holdModesReleaseEndsOneSwitchedOnBefore() {
        s.toggle(); s.modeKey(true); s.modeKey(false)
        assertFalse(s.on)
    }

    @Test fun releaseEndsWhatIsHeldOnly() {
        s.toggle(); s.holdKey(true); s.release(); assertTrue(s.on); assertFalse(s.hold)
        s.toggle(); assertFalse(s.on)
        s.holdKey(true); s.release(keepHold = true); assertTrue(s.on)
        s.clear(); assertEquals(false, s.on)
    }
}
