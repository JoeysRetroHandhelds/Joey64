package com.joeysretro.joey64.controls

import android.view.KeyEvent
import android.view.MotionEvent
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** One controller as two N64 controllers ([SecondPad]). */
class SecondPadTest {
    private fun k(code: Int) = PadInput.Key(code)
    private val base = ControlsSet.defaults()
    private fun on(s: SecondPad = SecondPad(), p1: PlayerSetup = base.players[0]) = base.with(0, p1.copy(second = s.copy(on = true)))
    private fun bit(b: N64Button) = 1 shl b.retroBit

    @Test fun offNothingChanges() {
        assertSame(base, base.playing())
        assertEquals("a netplay room: port 2 is someone else's", on(), on().playing(alone = false))
    }

    @Test fun aSetFromBeforeHasItOff() {
        val o = base.toJson(); o.getJSONArray("players").getJSONObject(0).remove("second")
        assertFalse(ControlsSet.fromJson(o).players[0].second.on)
        assertEquals(base, ControlsSet.fromJson(o))
    }

    @Test fun onGivesTheSetAtOnce() {
        val p = on().playing()
        val (a, b) = p.players
        assertEquals(StickSource.RightStick, a.stick); assertEquals(StickSource.LeftStick, b.stick)
        assertEquals(listOf(k(KeyEvent.KEYCODE_BUTTON_R2)), a.inputs(N64Button.Z)); assertEquals(listOf(k(KeyEvent.KEYCODE_BUTTON_L2)), b.inputs(N64Button.Z))
        assertEquals(k(KeyEvent.KEYCODE_DPAD_UP), a.buttons[N64Button.CUp])
        assertTrue("the D-pad presses the C buttons only", N64Button.DPAD.all { a.inputs(it).isEmpty() })
        assertTrue("controller 2 has Z alone", N64Button.entries.all { it == N64Button.Z || b.inputs(it).isEmpty() })
        assertTrue(b.plugged)
        assertEquals("A stays where it was", base.players[0].buttons[N64Button.A], a.buttons[N64Button.A])
    }

    @Test fun aPlayer2LeftOutDoesNotTakeItsPortAway() {
        assertEquals(3, NewPads.reloadedPorts(on().playing(), setOf(1)))
        val two = base.with(1, base.players[1].copy(device = DeviceChoice.Pad("d", "Pad")))
        assertEquals("off again: still left out", 1, NewPads.reloadedPorts(two.playing(), setOf(1)))
    }

    @Test fun bothPlayFromOneController() {
        val p = on().playing()
        val a = PlayerInput(p.players[0]); val b = PlayerInput(p.players[1])
        for (i in listOf(a, b)) { i.setAxes(0f, -1f, 1f, 0f); i.key(KeyEvent.KEYCODE_BUTTON_R2, true) }
        assertEquals(1f, a.stick().first, .01f); assertEquals(0f, a.stick().second, .01f)
        assertEquals(0f, b.stick().first, .01f); assertEquals(-1f, b.stick().second, .01f)
        assertEquals(bit(N64Button.Z), a.buttons()); assertEquals(0, b.buttons())
        for (i in listOf(a, b)) { i.key(KeyEvent.KEYCODE_BUTTON_R2, false); i.key(KeyEvent.KEYCODE_BUTTON_L2, true) }
        assertEquals(0, a.buttons()); assertEquals(bit(N64Button.Z), b.buttons())
    }

    @Test fun oneKeyPressesOneThing() {
        val l1 = k(KeyEvent.KEYCODE_BUTTON_L1)
        val s = SecondPad().withMore(N64Button.A, l1)
        assertEquals(l1, s.more[N64Button.A])
        val p = on(s).playing()
        assertEquals(bit(N64Button.A), PlayerInput(p.players[1]).apply { key(l1.code, true) }.buttons())
        assertEquals("controller 1 lost it", 0, PlayerInput(p.players[0]).apply { key(l1.code, true) }.buttons())
        // Picked again for Z of controller 1: controller 2's A lets it go.
        val z = s.withZ1(l1)
        assertEquals(l1, z.z1); assertTrue(z.more.isEmpty())
        assertEquals(null, s.withZ1(s.z2).z2)
    }

    @Test fun cButtonsOnTheirOwnKeys() {
        val x = k(KeyEvent.KEYCODE_BUTTON_X)
        val p1 = base.players[0].withInputs(N64Button.CUp, listOf(PadInput.Axis(MotionEvent.AXIS_RZ, false), x))
        val a = on(SecondPad(c = SecondPad.CButtons.Own), p1).playing().players[0]
        assertEquals("the stick's half goes", listOf(x), a.inputs(N64Button.CUp))
        assertEquals("the D-pad stays the D-pad", base.players[0].inputs(N64Button.DUp), a.inputs(N64Button.DUp))
        assertTrue(N64Button.C.all { on(SecondPad(c = SecondPad.CButtons.None), p1).playing().players[0].inputs(it).isEmpty() })
    }

    @Test fun theHoldGoneToZPressesNoCButtons() {
        val r2 = k(KeyEvent.KEYCODE_BUTTON_R2)
        val p1 = N64Button.C.fold(base.players[0].copy(cHold = r2)) { s, b -> s.with(b, k(KeyEvent.KEYCODE_BUTTON_A)) }
        val a = on(SecondPad(c = SecondPad.CButtons.Own), p1).playing().players[0]
        assertEquals(null, a.cHold)
        assertTrue(N64Button.C.all { a.inputs(it).isEmpty() })
    }

    @Test fun theSecondsPakIsPlayerTwosAndRumbleIsPlayerOnes() {
        val set = on(p1 = base.players[0].copy(rumbleStrength = 40, feel = StickFeel(invert = StickInvert.entries.last()))).let { it.with(1, it.players[1].copy(pak = Pak.Rumble)) }
        val b = set.playing().players[1]
        assertEquals(Pak.Rumble, b.pak); assertEquals(40, b.rumbleStrength)
        assertEquals("only looking is inverted", StickInvert.Off, b.feel.invert)
    }

    @Test fun savedAndReadBack() {
        val s = SecondPad(true, false, k(1), null, mapOf(N64Button.Start to k(2)), SecondPad.CButtons.Own)
        assertEquals(s, SecondPad.fromJson(JSONObject(s.toJson().toString())))
        assertEquals(on(s), ControlsSet.fromJson(on(s).toJson()))
        assertEquals("what plays is never saved as a controller", DeviceChoice.None, ControlsSet.fromJson(on().playing().toJson()).players[1].device)
        assertTrue("Second" in on().players[0].differences(base.players[0]))
        assertEquals(on().players[0], base.players[0].withRowsFrom(on().players[0], listOf("Second")))
    }

    @Test fun tipsOnlyForTheGamesChecked() {
        assertEquals(SecondPadTip.GoldenEye, SecondPadTip.of("NGEE")); assertEquals(SecondPadTip.PerfectDark, SecondPadTip.of("NPDP"))
        assertEquals(SecondPadTip.Robotron, SecondPadTip.of("NRXE"))
        for (c in listOf(null, "", "NGE", "NEPE", "NGEJ")) assertEquals(null, SecondPadTip.of(c))
    }
}
