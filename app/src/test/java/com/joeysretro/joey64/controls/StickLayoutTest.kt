package com.joeysretro.joey64.controls

import android.view.KeyEvent
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StickLayoutTest {
    @get:Rule val tmp = TemporaryFolder()
    private val all = ControlsSet.defaults()
    private val p = all.players[0]
    private val key = PadInput.Key(KeyEvent.KEYCODE_BUTTON_X)
    private val custom = p.withDirection(0, key).withAdded(N64Button.CLeft, key)

    @Test fun cButtonSlotsUseVisibleInputsWhileTriggersMoveTheStick() {
        val b = N64Button.CLeft
        val y = PadInput.Key(KeyEvent.KEYCODE_BUTTON_Y)
        for (trigger in PadInput.TRIGGERS) {
            val saved = p.copy(stick = StickSource.LeftStickTriggers)
                .withInputs(b, listOf(trigger, key)).withInputs(N64Button.Z, listOf(trigger))
            val played = saved.played()
            val first = Direction(N64Button.C.indexOf(b), true)
            val base = first.editBase(saved, played)
            assertEquals(key, first.get(base))
            val replaced = first.set(base, y)
            assertEquals(listOf(y), replaced.played().inputs(b))
            assertEquals(listOf(trigger), replaced.inputs(N64Button.Z))
            val add = first.copy(slot = played.inputs(b).size)
            assertEquals(listOf(key, y), add.set(base, y).inputs(b))
            val other = first.conflict(base, rightDirections[1])!!
            val swapped = other.set(first.set(base, rightDirections[1]), first.get(base))
            assertEquals(key, other.get(swapped))
            assertEquals(listOf(rightDirections[1]), swapped.inputs(b))
            assertEquals(listOf(trigger, key), saved.inputs(b))
        }
    }

    @Test fun legacyDetectionLeavesBindingsAlone() {
        val old = p.with(N64Button.CLeft, key)
        val data = old.toJson().apply { remove("split"); remove("editingCustom") }
        val read = PlayerSetup.fromJson(data, p)
        assertEquals(old, read)
        assertEquals(StickLayout.Custom, read.layout())
        assertEquals(StickLayout.Standard, p.layout())
    }

    @Test fun presetRoundTripsAndRestoresCustom() {
        for (choice in StickLayout.entries) {
            val preset = custom.selectLayout(choice)
            val loaded = PlayerSetup.fromJson(preset.toJson(), p)
            assertEquals(choice, loaded.layout())
            assertEquals(custom, loaded.selectLayout(StickLayout.Custom))
            assertEquals(p.inputs(N64Button.A), loaded.inputs(N64Button.A))
        }
    }

    @Test fun smoothThroughCentreAndOneGate() {
        val s = p.selectLayout(StickLayout.Shooter)
        val pad = PlayerInput(s)
        for (i in -100..100) {
            val x = i / 100f
            pad.setAxes(-0.9f, 0.47f, x, 0.9f)
            assertEquals(s.feel.apply(x, 0.47f, s.deadZone), pad.stick())
        }
        assertEquals(leftDirections[2], s.buttons[N64Button.CLeft])
        assertEquals(rightDirections[1], s.buttons[N64Button.CDown])
    }

    @Test fun keyGivesFullTiltAndReleases() {
        val pad = PlayerInput(p.withDirection(0, key))
        assertTrue(pad.uses(key.code))
        pad.key(key.code, true)
        assertEquals(-1f, pad.stick().second, 0.001f)
        pad.release()
        assertEquals(0f, pad.stick().second, 0.001f)
    }

    @Test fun swapped() {
        val s = p.selectLayout(StickLayout.Swapped)
        assertEquals(StickSource.RightStick, s.stick)
        assertEquals(leftDirections, N64Button.C.map { s.buttons[it] })
    }

    @Test fun portAndHardwareLimits() {
        for (choice in StickLayout.entries) assertEquals(choice == StickLayout.Custom, choice.available(0, false, true))
        assertFalse(StickLayout.Two.available(1, true, true))
        assertFalse(StickLayout.Two.available(0, true, false))
        val a = all.with(0, p.selectLayout(StickLayout.Two))
        val b = a.with(1, a.players[1].copy(device = DeviceChoice.Pad("id", "pad")))
        assertSame(b, b.playing())
        assertSame(a, a.playing(false))
        assertEquals(DeviceChoice.Second, a.playing().players[1].device)
    }

    @Test fun conflictAndCancel() {
        val d = Direction(2)
        val other = d.conflict(p, rightDirections[2])!!
        assertEquals(Direction(2, true), other)
        val moved = other.set(d.set(p, other.get(p)), d.get(p))
        assertEquals(leftDirections[2], other.get(moved))
        assertEquals(rightDirections[2], d.get(moved))
        assertEquals(all.players[0], p)
        assertEquals(leftDirections[2], d.get(p))
    }

    @Test fun twoReturnsTheSticksWhenADirectionChanges() {
        val two = custom.selectLayout(StickLayout.Two)
        assertFalse(two.withDirection(1, key).second.on)
        assertFalse(Direction(2, true).set(two, key).second.on)
        assertEquals(custom, two.selectLayout(StickLayout.Custom))
    }

    @Test fun movingADirectionInReverseAndChoosingAnotherInput() {
        val c = Direction(2, true)
        val taken = c.conflict(p, leftDirections[2])!!
        assertEquals(Direction(2), taken)
        val next = taken.set(c.set(p, leftDirections[2]), key)
        assertEquals(key, next.split[2])
        assertEquals(leftDirections[2], next.buttons[N64Button.CLeft])
        assertEquals(StickLayout.Custom, next.layout())
    }

    @Test fun resetLayoutRestoresAllRowsButLeavesOtherChanges() {
        val store = ControlsStore(tmp.newFolder())
        store.saveAll(all.with(0, custom))
        val editor = ControlsEditor(store, "Test") { p }
        editor.set(0, custom.selectLayout(StickLayout.Shooter).copy(deadZone = 23))
        editor.resetRow(0, "Layout")
        assertEquals(custom.copy(deadZone = 23), store.forGame("Test").players[0])
        assertEquals(setOf("DeadZone"), store.ownRows("Test")[0])
    }

    @Test fun globalGameAndProfile() {
        val dir = tmp.newFolder()
        val store = ControlsStore(dir)
        val s = custom.selectLayout(StickLayout.Shooter)
        store.saveAll(all.with(0, custom))
        store.saveGame("Test", all.with(0, s))
        store.saveProfile(Profile("Aim", 1L, "Pad", s))
        val read = ControlsStore(dir)
        assertEquals(custom, read.all().players[0])
        assertEquals(s, read.forGame("Test").players[0])
        assertEquals(s, Profile.applyTo(p, read.profiles().single()))
        read.saveAll(all.with(0, p.selectLayout(StickLayout.Swapped)))
        assertEquals(s, read.forGame("Test").players[0])
    }
}
