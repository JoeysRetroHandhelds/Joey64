package com.joeysretro.joey64.controls

import android.view.KeyEvent
import com.joeysretro.joey64.controls.AutoMap.FaceCodes
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Controls › Stick's "Left stick and triggers" (approved triggers mockup 2026-12-22). */
class StickTriggersTest {
    @get:Rule val tmp = TemporaryFolder()
    private val L2 = PadInput.Key(KeyEvent.KEYCODE_BUTTON_L2)
    private val R2 = PadInput.Key(KeyEvent.KEYCODE_BUTTON_R2)
    private val base = AutoMap.byPosition(DeviceChoice.BuiltIn, FaceCodes.POSITION)
    private val trig = base.copy(stick = StickSource.LeftStickTriggers)
    private fun bit(b: N64Button) = 1 shl b.retroBit

    @Test fun `R2 is up, L2 is down, as far as they go, and full stays full`() {
        val p = PlayerInput(trig.copy(deadZone = 0))
        p.setTriggers(0f, 0.5f); assertEquals(-0.5f, p.stick().second, 0.001f)
        p.setTriggers(0f, 1f); assertEquals(-1f, p.stick().second, 0.001f)
        p.setTriggers(0.25f, 0f); assertEquals(0.25f, p.stick().second, 0.001f)
        p.setTriggers(0f, 0f); assertEquals(0f, p.stick().second, 0f)
    }

    @Test fun `both at once add up`() {
        val p = PlayerInput(trig.copy(deadZone = 0))
        p.setTriggers(1f, 1f); assertEquals(0f, p.stick().second, 0f)
        p.setTriggers(0.25f, 1f); assertEquals(-0.75f, p.stick().second, 0.001f)
    }

    @Test fun `the left stick steers only, and a bend takes nothing off full gas`() {
        val p = PlayerInput(trig)
        p.setAxes(0f, -1f, 0f, 0f); assertEquals(0f to 0f, p.stick())
        p.setAxes(1f, 0.4f, 0f, 0f); p.setTriggers(0f, 1f)
        assertEquals(1f, p.stick().first, 0.001f); assertEquals(-1f, p.stick().second, 0.001f)
    }

    @Test fun `dead zone, range and curve work on each, swap and invert on the steering only`() {
        val p = PlayerInput(trig.copy(deadZone = 10))
        p.setTriggers(0f, 0.09f); assertEquals(0f, p.stick().second, 0f)
        p.setTriggers(0f, 0.55f); assertEquals(-0.5f, p.stick().second, 0.001f)
        val f = PlayerInput(trig.copy(deadZone = 0, feel = StickFeel(range = 50, invert = StickInvert.Both, swap = true)))
        f.setAxes(0f, 1f, 0f, 0f); f.setTriggers(0f, 1f)
        assertEquals(-0.5f, f.stick().first, 0.001f); assertEquals(-0.5f, f.stick().second, 0.001f)
    }

    @Test fun `L2 and R2 press nothing, by axis or by key`() {
        val s = trig.withInputs(N64Button.R, listOf(PadInput.Key(KeyEvent.KEYCODE_BUTTON_R1), R2))
        val p = PlayerInput(s)
        p.setTriggers(1f, 1f); assertEquals(0, p.buttons())
        p.key(L2.code, true); p.key(R2.code, true); assertEquals(0, p.buttons())
        assertTrue(p.uses(L2.code)); assertTrue(p.uses(R2.code))
        p.key(KeyEvent.KEYCODE_BUTTON_R1, true); assertEquals(bit(N64Button.R), p.buttons())
    }

    @Test fun `the other stick choices keep their triggers`() {
        val p = PlayerInput(base)
        p.setTriggers(1f, 0f); assertEquals(bit(N64Button.Z), p.buttons()); assertEquals(0f to 0f, p.stick())
        p.setup = trig; assertEquals(0, p.buttons())
        p.setup = base; assertEquals(bit(N64Button.Z), p.buttons())
    }

    @Test fun `triggers that only click give full tilt by their keys`() {
        val p = PlayerInput(trig)
        p.key(R2.code, true); assertEquals(-1f, p.stick().second, 0.001f)
        p.key(L2.code, true); assertEquals(0f, p.stick().second, 0f)
        p.key(R2.code, false); assertEquals(1f, p.stick().second, 0.001f)
        p.release(); assertEquals(0f to 0f, p.stick())
    }

    @Test fun `a pad that sends a key and a depth goes by the depth`() {
        val p = PlayerInput(trig.copy(deadZone = 0))
        p.setTriggers(0f, 0.3f); p.key(R2.code, true); p.setTriggers(0f, 0.6f)
        assertEquals(-0.6f, p.stick().second, 1e-3f)
        p.key(R2.code, false); p.setTriggers(0f, 0f); assertEquals(0f, p.stick().second, 1e-3f)
        // The next pull's key first, before its depth.
        p.key(R2.code, true); assertEquals(0f, p.stick().second, 1e-3f)
        p.setTriggers(0f, 0.4f); assertEquals(-0.4f, p.stick().second, 1e-3f)
        p.key(R2.code, false); p.setTriggers(0f, 0f)
        // The handheld's trigger setting changed to Digital: keys alone count again from the second press.
        p.key(R2.code, true); p.key(R2.code, false); p.key(R2.code, true)
        assertEquals(-1f, p.stick().second, 1e-3f)
    }

    @Test fun `a trigger that is a hotkey now doesn't move the stick`() {
        val p = PlayerInput(trig)
        p.setTriggers(0f, 1f, forStickR = 0f); assertEquals(0f, p.stick().second, 0f)
        p.setTriggers(0f, 1f); p.release(); assertEquals(0f, p.stick().second, 0f)
    }

    @Test fun `what lost its trigger is named and comes back`() {
        val s = trig.copy(cHold = R2)
        assertEquals(listOf(N64Button.Z to L2, null to R2), s.takenByStick())
        assertEquals(emptyList<PadInput>(), s.played().inputs(N64Button.Z)); assertEquals(null, s.cHoldPlayed())
        assertEquals(listOf(L2), s.copy(stick = StickSource.LeftStick).played().inputs(N64Button.Z))
        assertTrue(base.takenByStick().isEmpty())
        val extra = trig.withInputs(N64Button.Z, listOf(L2, PadInput.Key(KeyEvent.KEYCODE_BUTTON_L1)))
        assertEquals(listOf(PadInput.Key(KeyEvent.KEYCODE_BUTTON_L1)), extra.played().inputs(N64Button.Z))
        assertTrue(trig.with(N64Button.Z, PadInput.Key(KeyEvent.KEYCODE_BUTTON_L1)).takenByStick().isEmpty())
    }

    @Test fun `one game, one player, and Use global puts it back`() {
        val store = ControlsStore(tmp.root)
        store.saveAll(ControlsSet.defaults())
        val e = ControlsEditor(store, "Beetle Adventure Racing") { it }
        e.set(1, e.shown.players[1].copy(stick = StickSource.LeftStickTriggers))
        assertEquals(setOf("Stick"), e.changed(1)); assertTrue(e.changed(0).isEmpty())
        val again = ControlsStore(tmp.root)
        assertEquals(StickSource.LeftStickTriggers, again.forGame("Beetle Adventure Racing").players[1].stick)
        assertEquals(StickSource.LeftStick, again.forGame("Beetle Adventure Racing").players[0].stick)
        assertEquals(StickSource.LeftStick, again.forGame("Mario Kart 64").players[1].stick)
        e.resetRow(1, "Stick")
        assertEquals(L2, e.shown.players[1].played().buttons[N64Button.Z]); assertTrue(store.gamesWithOwn().isEmpty())
    }

    @Test fun `saved and read back, and an unknown one falls back`() {
        val o = JSONObject(trig.toJson().toString())
        assertEquals(trig, PlayerSetup.fromJson(o, base))
        assertEquals(StickSource.LeftStick, PlayerSetup.fromJson(o.put("stick", "FromTheFuture"), base).stick)
    }

    @Test fun `only-click triggers are told by three presses with nothing between`() {
        val d = TriggerDepth()
        assertFalse(d.onlyClicked(1))
        repeat(2) { d.axes(1, 1f, 0f); d.axes(1, 0f, 0f) }; assertFalse(d.onlyClicked(1))
        d.axes(1, 0f, 1f); assertTrue(d.onlyClicked(1)); assertFalse(d.onlyClicked(2))
        d.axes(1, 0f, 0.4f); assertFalse(d.onlyClicked(1))
        repeat(3) { d.key(2, L2.code) }; assertTrue(d.onlyClicked(2))
        d.axes(2, 0.3f, 0f); assertFalse(d.onlyClicked(2))
        repeat(5) { d.key(3, KeyEvent.KEYCODE_BUTTON_A) }; assertFalse(d.onlyClicked(3))
    }
}
