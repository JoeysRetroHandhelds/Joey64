package com.joeysretro.joey64.controls

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The Retroid Pocket 5 / G2 / Nova pad's Xbox position, 2022:3002, and all.json players saved without buttons (2026-12-01). */
class RetroidXboxTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun xboxPositionIsTheBuiltInPadOnlyByItsOwnName() {
        assertFalse(AutoMap.retroidPassThrough(0x2022, 0x3002, "Xbox Wireless Controller"))
        assertTrue(AutoMap.retroidPassThrough(0x2022, 0x3002, "8BitDo 64 BT"))
        assertTrue(AutoMap.passedOn(0x2022, 0x3002, "Retroid Pocket Controller"))
        // 3001's rule unchanged
        assertTrue(AutoMap.retroidPassThrough(0x2022, 0x3001, "8BitDo 64 BT"))
        assertFalse(AutoMap.retroidPassThrough(0x2022, 0x3001, "Retroid Pocket Controller"))
        assertFalse(AutoMap.retroidPassThrough(0x2022, 0x3001, "X-Box Controller"))
    }

    @Test fun playersSavedWithoutButtonsGetTheDevicesOwn() {
        val store = ControlsStore(tmp.root)
        // The test devices' rumble-off file: players with only rumbleOn.
        File(tmp.root, "all.json").writeText("""{"version": 1, "players": [{"rumbleOn": "Off"}, {"rumbleOn": "Off"}, {"rumbleOn": "Off"}, {"rumbleOn": "Off"}]}""")
        val nintendo = ControlsSet.defaults().with(0, AutoMap.byPosition(DeviceChoice.BuiltIn, AutoMap.FaceCodes.NINTENDO_LABELS))
        assertTrue(store.fillButtonsFrom(nintendo))
        val p1 = store.all().players[0]
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_B), p1.buttons[N64Button.A])   // bottom on a Nintendo-letter pad
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_Y), p1.buttons[N64Button.B])   // left
        assertEquals(RumbleOn.Off, p1.rumbleOn)                                           // its own setting kept
        assertFalse(store.fillButtonsFrom(nintendo))                                     // once: buttons are saved now
    }

    @Test fun aWholeSetIsLeftAlone() {
        val store = ControlsStore(tmp.root)
        val mine = ControlsSet.defaults().with(0, ControlsSet.defaults().players[0].with(N64Button.A, PadInput.Key(KeyEvent.KEYCODE_BUTTON_R1)))
        store.saveAll(mine)
        assertFalse(store.fillButtonsFrom(ControlsSet.defaults().with(0, AutoMap.byPosition(DeviceChoice.BuiltIn, AutoMap.FaceCodes.NINTENDO_LABELS))))
        assertEquals(PadInput.Key(KeyEvent.KEYCODE_BUTTON_R1), store.all().players[0].buttons[N64Button.A])
    }
}
