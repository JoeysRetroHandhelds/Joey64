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
        s.holdKey(true); s.clear(); assertEquals(false, s.on)
    }

    @Test fun twoControllersHolding() {
        s.holdKey(1, true); s.holdKey(2, true); s.holdKey(1, false); assertTrue(s.on)
        s.holdKey(2, false); assertFalse(s.on)
    }

    @Test fun aControllerThatGoesAwayLetsGo() {
        s.holdKey(1, true); s.modeKey(2, true)
        s.gone(1); assertTrue(s.heldBy(2)); assertTrue(s.on)
        s.gone(2); assertFalse(s.on)
        s.toggle(); s.holdKey(1, true); s.gone(1); assertTrue(s.on) // switched on stays
    }

    @Test fun theHotkeyButtonEndsOnlyItsOwnControllersChords() {
        s.holdKey(1, true); s.modeKey(1, true); s.holdKey(2, true)
        s.hotkeyUp(1, modeAlone = false, holdAlone = true); assertFalse(s.held); assertTrue(s.hold)
        s.hotkeyUp(1, modeAlone = false, holdAlone = false); assertTrue(s.hold) // the other one's
        s.hotkeyUp(2, modeAlone = false, holdAlone = false); assertFalse(s.on)
        s.modeKey(1, true); s.hotkeyUp(1, modeAlone = true, holdAlone = false); assertTrue(s.on)
    }

    private fun FastForwardState.holdKey(down: Boolean) = holdKey(1, down)
    private fun FastForwardState.modeKey(down: Boolean) = modeKey(1, down)
}
