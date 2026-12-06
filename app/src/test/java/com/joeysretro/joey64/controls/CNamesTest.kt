package com.joeysretro.joey64.controls

import com.joeysretro.joey64.TestWords
import android.view.KeyEvent
import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 5g option A (Joey 2026-11-28): N64-shaped pads name their C buttons "C ↑", other pads keep "R stick ↑". */
class CNamesTest {
    private val allKeys: (IntArray) -> BooleanArray = { BooleanArray(it.size) { true } }

    private fun cn(vendor: Int, product: Int, name: String) =
        InputNames.cNames(AutoMap.layoutsFor(vendor, product, name, allKeys, true).firstOrNull())

    @Test fun eightBitDo64NamesItsCButtons() {
        val c = cn(0x2dc8, 0x3019, "8BitDo 64 BT")!!
        assertEquals("C ↑", InputNames.of(TestWords, PadInput.Axis(MotionEvent.AXIS_RZ, false), null, c))
        assertEquals("C →", InputNames.of(TestWords, PadInput.Axis(MotionEvent.AXIS_Z, true), null, c))
        assertEquals("A", InputNames.of(TestWords, PadInput.Key(KeyEvent.KEYCODE_BUTTON_A), null, c))
        val s = AutoMap.fromLayout(DeviceChoice.BuiltIn, AutoMap.layoutsFor(0x2dc8, 0x3019, "8BitDo 64 BT", allKeys, true).first())
        assertEquals("C ↑↓←→", InputNames.group(TestWords, s, N64Button.C, c))
        assertEquals("C ←", InputNames.list(TestWords, s.inputs(N64Button.CLeft), null, c))
    }

    @Test fun passedOnEightBitDo64IsKnownByName() {
        // Odin 3 Portal 2026-11-26: Joey's pad arrives as 2020:0111 with its own name.
        val c = cn(0x2020, 0x0111, "8BitDo 64 BT")
        assertEquals("C ↓", InputNames.of(TestWords, PadInput.Axis(MotionEvent.AXIS_RZ, true), null, c))
    }

    @Test fun otherPadsKeepRightStick() {
        assertNull(cn(0x045e, 0x0b13, "Xbox Wireless Controller"))
        assertEquals("R stick ↑", InputNames.of(TestWords, PadInput.Axis(MotionEvent.AXIS_RZ, false), null, null))
        val d = ControlsSet.defaults().players[0]
        assertEquals("Right stick", InputNames.group(TestWords, d, N64Button.C, null))
    }

    @Test fun remappedCButtonSplitsTheGroup() {
        val l = AutoMap.layoutsFor(0x2dc8, 0x3019, "8BitDo 64 BT", allKeys, true).first()
        val c = InputNames.cNames(l)!!
        val s = AutoMap.fromLayout(DeviceChoice.BuiltIn, l)
        val swapped = s.copy(buttons = s.buttons + (N64Button.CUp to PadInput.Axis(MotionEvent.AXIS_RZ, true)) +
            (N64Button.CDown to PadInput.Axis(MotionEvent.AXIS_RZ, false)))
        assertNull(InputNames.group(TestWords, swapped, N64Button.C, c))
        assertEquals("C ↓", InputNames.list(TestWords, swapped.inputs(N64Button.CUp), null, c))
    }
}
