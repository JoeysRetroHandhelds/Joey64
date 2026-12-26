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
        s.modeKey(true); assertEquals(Hotkeys.adaptiveSpeed(0.5f, 400), s.percent)
        s.holdKey(true); assertEquals(400, s.percent) // the full speed, not the trigger's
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
        s.hotkeyUp(1, keys(hold = true)); assertFalse(s.held); assertTrue(s.hold)
        s.hotkeyUp(1, keys()); assertTrue(s.hold) // the other one's
        s.hotkeyUp(2, keys()); assertFalse(s.on)
        s.modeKey(1, true); s.hotkeyUp(1, keys(mode = true)); assertTrue(s.on)
    }

    @Test fun theSpeedIsThatOfOneStillHolding() {
        val a = adaptive.copy(ffSpeed = 200); val b = adaptive.copy(ffSpeed = Hotkeys.FF_NO_LIMIT)
        s.modeKey(1, true, a, 0.5f); s.modeKey(2, true, b, 1f); assertEquals(Hotkeys.FF_NO_LIMIT, s.percent)
        s.gone(2); assertEquals(Hotkeys.adaptiveSpeed(0.5f, 200), s.percent) // at once, not at its next move
        s.modeKey(2, true, b, 1f); s.trigger(1, 0.7f); assertEquals(Hotkeys.FF_NO_LIMIT, s.percent)
        s.modeKey(2, false, b); assertEquals(Hotkeys.adaptiveSpeed(0.7f, 200), s.percent)
        s.modeKey(2, true, b, 1f); s.modeKey(1, false, a); assertEquals(Hotkeys.FF_NO_LIMIT, s.percent)
        s.hotkeyUp(2, keys()); assertFalse(s.on)
    }

    @Test fun holdToFastForwardUsesItsOwnControllersSpeed() {
        s.modeKey(1, true, adaptive.copy(ffSpeed = 200), 0.5f); s.holdKey(2, true, Hotkeys(ffSpeed = 300)); assertEquals(300, s.percent)
        s.holdKey(2, false, Hotkeys(ffSpeed = 300)); assertEquals(Hotkeys.adaptiveSpeed(0.5f, 200), s.percent)
        s.toggle(Hotkeys(ffSpeed = 150)); assertEquals(150, s.percent)
        s.toggle(Hotkeys(ffSpeed = 300)); assertEquals(Hotkeys.adaptiveSpeed(0.5f, 200), s.percent)
        s.clear(); s.toggle(Hotkeys(ffSpeed = 150)); s.reload(Hotkeys(ffSpeed = 250)); assertEquals(250, s.percent)
    }

    private val adaptive = Hotkeys(ffMode = FastForwardMode.Adaptive, ffSpeed = 400)
    private fun keys(mode: Boolean = false, hold: Boolean = false) = Hotkeys(alone = setOfNotNull(
        HotkeyAction.FastForward.takeIf { mode }, HotkeyAction.FastForwardHold.takeIf { hold }))
    private fun FastForwardState.toggle() = toggle(adaptive)
    private fun FastForwardState.holdKey(id: Int, down: Boolean) = holdKey(id, down, adaptive)
    private fun FastForwardState.modeKey(id: Int, down: Boolean) = modeKey(id, down, adaptive, 0.5f)
    private fun FastForwardState.holdKey(down: Boolean) = holdKey(1, down)
    private fun FastForwardState.modeKey(down: Boolean) = modeKey(1, down)
}
