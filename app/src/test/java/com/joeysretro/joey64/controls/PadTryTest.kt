package com.joeysretro.joey64.controls

import android.view.KeyEvent
import com.joeysretro.joey64.controls.PadTry.Line
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** View controller's live test (controller-test mockup 2026-12-26): what lights up and what its line says. */
class PadTryTest {
    private val a = KeyEvent.KEYCODE_BUTTON_A; private val l2 = KeyEvent.KEYCODE_BUTTON_L2; private val r1 = KeyEvent.KEYCODE_BUTTON_R1
    private val select = KeyEvent.KEYCODE_BUTTON_SELECT; private val r3 = KeyEvent.KEYCODE_BUTTON_THUMBR
    private fun k(c: Int) = PadInput.Key(c)
    private val set = ControlsSet.defaults().let { s -> s.with(0, s.players[0].copy(device = DeviceChoice.BuiltIn, stick = StickSource.LeftStick, cHold = null, latch = emptySet(), macros = emptyList(),
        buttons = N64Button.entries.associateWith { null } + mapOf(N64Button.A to k(a), N64Button.Z to k(l2), N64Button.CUp to PadInput.RIGHT_STICK.getValue(N64Button.CUp)))) }
    private fun pad(s: ControlsSet = set, h: Hotkeys = Hotkeys()) = PadTry(0, s, h)
    private fun PadTry.rest(lx: Float = 0f, ly: Float = 0f, rx: Float = 0f, ry: Float = 0f, hx: Float = 0f, hy: Float = 0f, lt: Float = 0f, rt: Float = 0f) = axes(lx, ly, rx, ry, hx, hy, lt, rt)

    @Test fun aHeldButtonLightsUpAndGoesOutAgain() {
        val p = pad()
        val on = p.key(a, true)
        assertEquals(setOf(N64Button.A), on.lit); assertEquals(Line.Gets(k(a), listOf(N64Button.A), false), on.line)
        val off = p.key(a, false)
        assertTrue(off.lit.isEmpty()); assertEquals("the line stays", on.line, off.line)
    }

    @Test fun aButtonWithNothingOnItSaysSo() {
        assertEquals(Line.Nothing(k(r3)), pad().key(r3, true).line)
    }

    @Test fun hotkeysNeverReachTheGame() {
        // R1 is Save state with the hotkey button, and the N64's R alone.
        val s = set.with(0, set.players[0].with(N64Button.R, k(r1)))
        val p = pad(s)
        assertEquals(Line.HotkeyButton(k(select)), p.key(select, true).line)
        val r = p.key(r1, true)
        assertEquals(Line.Action(k(r1), HotkeyAction.Save, select), r.line); assertTrue(r.lit.isEmpty())
        p.key(select, false)
        assertTrue("its release is the hotkey's too", p.key(r1, false).lit.isEmpty())
        assertEquals(setOf(N64Button.R), p.key(r1, true).lit)
    }

    @Test fun aMacrosButtonIsTheMacros() {
        val s = set.with(0, set.players[0].copy(macros = listOf(Macro("Combo", key = a))))
        val r = pad(s).key(a, true)
        assertEquals(Line.PlaysMacro(k(a), "Combo", null), r.line); assertTrue(r.lit.isEmpty())
    }

    @Test fun aTriggerWithDepthGoesByItsDepth() {
        val p = pad()
        p.rest(lt = 0.1f)
        assertTrue("its key copy comes at the first touch", p.key(l2, true).lit.isEmpty())
        val on = p.rest(lt = 0.8f)
        assertEquals(setOf(N64Button.Z), on.lit); assertEquals(Line.Gets(k(l2), listOf(N64Button.Z), false), on.line)
        assertTrue(p.rest().lit.isEmpty())
    }

    @Test fun aTriggerNobodyUsesSaysSoOnce() {
        val p = pad()
        assertEquals(Line.Nothing(k(KeyEvent.KEYCODE_BUTTON_R2)), p.rest(rt = 0.9f).line)
        p.key(a, true)
        assertEquals("still held: not said again", Line.Gets(k(a), listOf(N64Button.A), false), p.rest(rt = 0.95f).line)
    }

    @Test fun theStickAndItsCButtons() {
        val p = pad()
        val s = p.rest(lx = 1f)
        assertTrue(s.x > 0.9f); assertEquals("a stick moved says nothing", Line.Idle, s.line)
        val c = p.rest(ry = -1f)
        assertEquals(setOf(N64Button.CUp), c.lit)
        assertEquals(Line.Gets(PadInput.RIGHT_STICK.getValue(N64Button.CUp), listOf(N64Button.CUp), false), c.line)
        assertEquals(0f, p.rest().x)
    }

    @Test fun aDpadThatMovesTheStick() {
        val r = pad(set.with(0, set.players[0].copy(stick = StickSource.DPad))).rest(hx = 1f)
        assertEquals(Line.Gets(k(KeyEvent.KEYCODE_DPAD_RIGHT), emptyList(), true), r.line); assertTrue(r.x > 0.9f)
    }

    @Test fun tapToHoldStaysLitUntilTheNextPress() {
        val p = pad(set.with(0, set.players[0].copy(latch = setOf(N64Button.A))))
        p.key(a, true)
        assertEquals(setOf(N64Button.A), p.key(a, false).lit)
        val off = p.key(a, true)
        assertTrue(off.lit.isEmpty()); assertEquals(Line.Gets(k(a), listOf(N64Button.A), false), off.line)
    }

    @Test fun theSecondControllersButtons() {
        val s = set.with(0, set.players[0].copy(second = SecondPad(on = true))).playing()
        val p = PadTry(0, s, Hotkeys())
        val z1 = p.rest(rt = 1f)
        assertEquals(Line.Gets(k(KeyEvent.KEYCODE_BUTTON_R2), listOf(N64Button.Z), false), z1.line)
        val z2 = p.rest(rt = 1f, lt = 1f)
        assertEquals(Line.SecondGets(k(l2), listOf(N64Button.Z)), z2.line); assertEquals(setOf(N64Button.Z), z2.lit)
    }

    @Test fun whoseControllerItIs() {
        val pro = DeviceChoice.Pad("pro", "8BitDo Pro 2")
        val s = set.with(1, set.players[1].copy(device = pro))
        assertEquals(1, PadTry.playerOf(s, builtIn = false) { it == pro })
        assertEquals(0, PadTry.playerOf(s, builtIn = true) { false })
        assertEquals(null, PadTry.playerOf(s, builtIn = false) { false })
        val r = pad().other("8BitDo Pro 2", 1)
        assertEquals(Line.OtherPad("8BitDo Pro 2", 1), r.line); assertTrue(r.lit.isEmpty())
    }

    @Test fun lettingGoClearsWhatWasHeld() {
        val p = pad()
        p.key(a, true); p.rest(lx = 1f)
        val r = p.release()
        assertTrue(r.lit.isEmpty()); assertEquals(0f, r.x)
        assertTrue("a release that comes late does nothing", p.key(a, false).lit.isEmpty())
    }
}
