package com.joeysretro.joey64.controls

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HotkeyPressesTest {
    private val l2 = KeyEvent.KEYCODE_BUTTON_L2
    private val up = KeyEvent.KEYCODE_DPAD_UP
    private val left = KeyEvent.KEYCODE_DPAD_LEFT
    private val one = HotkeyPad(Hotkeys())
    private val two = HotkeyPad(Hotkeys())

    private fun HotkeyPresses.down(device: Int, code: Int, a: HotkeyAction, pad: HotkeyPad, withButton: Boolean = true) =
        HotkeyPress(device, code, a, pad, withButton).also { press(it) }

    /** A spare controller held rewind and was unplugged: that press is there to be ended, whatever player it had. */
    @Test fun aControllerThatGoesEndsItsOwn() {
        val p = HotkeyPresses()
        val x = p.down(5, l2, HotkeyAction.Rewind, one)
        p.down(6, up, HotkeyAction.VolumeUp, two)
        assertEquals(listOf(x), p.gone(5))
        assertTrue(p.ends(x))
        assertNull(p[5, l2])
        assertEquals(HotkeyAction.VolumeUp, p[6, up]?.action)
    }

    /** Player 2's hotkey button let go leaves player 1's rewind on, also when both hold rewind. */
    @Test fun anotherControllersHotkeyButtonEndsNothingHere() {
        val p = HotkeyPresses()
        val mine = p.down(5, l2, HotkeyAction.Rewind, one, withButton = false)
        val theirs = p.down(6, l2, HotkeyAction.Rewind, two)
        assertEquals(listOf(theirs), p.withButtonOf(two, 6))
        assertFalse(p.ends(theirs))     // player 1 still holds it
        assertTrue(p.ends(mine))
    }

    /** The hotkey button let go first: its hotkeys end once, and each button's own release is still theirs, not the game's. */
    @Test fun theHotkeyButtonLetGoFirst() {
        val p = HotkeyPresses()
        val x = p.down(5, l2, HotkeyAction.Rewind, one)
        val alone = p.down(5, up, HotkeyAction.VolumeUp, one, withButton = false)
        assertEquals(listOf(x), p.withButtonOf(one, 5))
        assertTrue(p.ends(x))
        assertEquals(x, p.take(5, l2))
        assertFalse(p.ends(x))
        assertTrue(p.ends(alone))
    }

    /** Fast-forward counts its own holds, so each release goes to it. */
    @Test fun fastForwardGetsEveryRelease() {
        val p = HotkeyPresses()
        val a = p.down(5, l2, HotkeyAction.FastForwardHold, one, withButton = false)
        val b = p.down(6, l2, HotkeyAction.FastForwardHold, two, withButton = false)
        assertTrue(p.ends(a)); assertTrue(p.ends(b))
    }

    /** An identical controller went and this one has another number: its release ends what its press started. */
    @Test fun theReleaseEndsWhatThePressStarted() {
        val p = HotkeyPresses()
        p.down(6, l2, HotkeyAction.FastForwardHold, two, withButton = false)
        p.gone(5)
        assertEquals(HotkeyAction.FastForwardHold, p.take(6, l2)?.action)
        // Its hotkey button is another's by then: what it held with it ends by the controller.
        val x = p.down(6, up, HotkeyAction.VolumeUp, two)
        assertEquals(listOf(x), p.withButtonOf(one, 6))
    }

    /** The same button on two controllers is two presses. */
    @Test fun twoControllersOneButton() {
        val p = HotkeyPresses()
        val a = p.down(5, l2, HotkeyAction.Rewind, one); val b = p.down(6, l2, HotkeyAction.VolumeUp, two)
        assertEquals(a, p.take(5, l2)); assertEquals(b, p[6, l2])
    }

    /** A direction is a press when pushed and a release in the middle; a diagonal is two; rolling to the other side lets go first. */
    @Test fun aHatsDirectionsAreKeys() {
        val h = HatKeys()
        assertEquals(emptyList<Pair<Int, Boolean>>(), h.moved(5, 0f, 0f))
        assertEquals(listOf(up to true), h.moved(5, 0f, -1f))
        assertEquals(emptyList<Pair<Int, Boolean>>(), h.moved(5, 0f, -1f))
        assertEquals(listOf(left to true), h.moved(5, -1f, -1f))
        assertEquals(listOf(left to false, KeyEvent.KEYCODE_DPAD_RIGHT to true), h.moved(5, 1f, -1f))
        assertEquals(listOf(up to true), h.moved(6, 0f, -1f))       // another controller's own
        assertEquals(listOf(KeyEvent.KEYCODE_DPAD_RIGHT to false, up to false), h.moved(5, 0f, 0f))
        h.clear()
        assertEquals(listOf(up to true), h.moved(6, 0f, -1f))
    }

    /** Every button, trigger, stick and D-pad direction is let go; what Tap to hold keeps stays. */
    @Test fun lettingGoOfTheController() {
        val z = PadInput.Key(KeyEvent.KEYCODE_BUTTON_L1)
        val i = PlayerInput(PlayerSetup(DeviceChoice.BuiltIn, buttons = mapOf(N64Button.Z to z, N64Button.A to PadInput.Key(KeyEvent.KEYCODE_BUTTON_A)), latch = setOf(N64Button.Z)))
        i.key(KeyEvent.KEYCODE_BUTTON_L1, true); i.buttons(); i.key(KeyEvent.KEYCODE_BUTTON_L1, false); i.buttons()
        i.key(KeyEvent.KEYCODE_BUTTON_A, true); i.setAxes(1f, 0f, 0f, 0f)
        assertEquals((1 shl N64Button.Z.retroBit) or (1 shl N64Button.A.retroBit), i.buttons())
        assertTrue(i.stick().first > 0.5f)
        i.releasePad()
        assertEquals(1 shl N64Button.Z.retroBit, i.buttons())
        assertEquals(0f to 0f, i.stick())
    }
}
