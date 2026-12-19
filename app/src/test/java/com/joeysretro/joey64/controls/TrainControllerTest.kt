package com.joeysretro.joey64.controls

import android.view.KeyEvent
import org.junit.Assert.*
import org.junit.Test

class TrainControllerTest {
    private val md5 = "772fa166e5db51effc77fb8d832ac4d2"
    private val set = ControlsSet.defaults()
    private val train = TrainController().apply { configure(md5, set, false) }

    // Decode RetroPad IDs independently to the two Joybus bytes.
    private fun wire() = listOf(0x8000,0x4000,32,4096,2048,1024,512,256,4,8,2,1,8192,16)
        .foldIndexed(0) { bit, word, value -> if (train.mask and (1 shl bit) != 0) word or value else word }

    @Test fun everyDetentAndEndStop() {
        for ((power, high) in listOf(40,33,32,9,8,1).withIndex()) {
            for (low in listOf(14,13,12,11,10,9,8,7,6,0)) {
                assertEquals(high * 256 + low, wire())
                train.axes(0f, 1f)
                train.axes(0f, 0f)
            }
            assertEquals(high * 256, wire())
            repeat(10) { train.axes(0f,-1f); train.axes(0f,0f) }
            train.axes(-1f,0f)
            train.axes(0f,0f)
            if (power == 5) assertEquals(0x010e, wire())
        }
    }

    @Test fun centreRequiredEvenAfterReversingAndReloading() {
        train.axes(-.64f,.64f)
        assertEquals(0x280e, wire())
        train.axes(-.65f,.65f)
        train.configure(md5, set, false)
        train.release()
        train.axes(-.31f,.31f)
        train.axes(1f,-1f)
        assertEquals(0x210d, wire())
        train.axes(.30f,-.30f)
        train.axes(1f,-1f)
        assertEquals(0x280e, wire())
    }

    @Test fun buttonAndSoloSelect() {
        for ((code, bit) in listOf(96 to 0x4000,97 to 0x8000,99 to 32,108 to 4096,109 to 16)) {
            train.key(code,true)
            assertEquals(0x280e or bit,wire())
            train.key(code,false)
            assertEquals(0x280e,wire())
        }
        train.beginPrefix(KeyEvent.KEYCODE_BUTTON_SELECT)
        train.cancelPrefix()
        assertEquals(0,train.finishPrefix())
        train.beginPrefix(109)
        assertEquals(8192,train.finishPrefix())
        assertEquals(0,train.finishPrefix())
    }

    @Test fun scopedNoMutationOrTakeover() {
        val before = set.toJson().toString()
        for (id in listOf(null, "ND6J", md5 + "0", "Densha de Go! 64")) {
            train.configure(md5.uppercase(), set, false)
            train.axes(-1f,1f)
            train.key(96,true)
            train.configure(id,set,false)
            assertEquals(0,train.mask)
        }
        val pad = DeviceChoice.Pad("id","pad")
        for (conflict in listOf(set.with(0,set.players[0].copy(device=pad)),
            set.with(2,set.players[2].copy(device=pad)),set.with(2,set.players[2].copy(pak=Pak.Transfer)))) {
            train.configure(md5,set,false)
            train.configure(md5,conflict,false)
            assertFalse(train.active)
        }
        train.configure(md5,set,true)
        assertFalse(train.active)
        train.configure(md5,set.with(3,set.players[3].copy(device=pad)),false)
        assertEquals(0x280e,wire())
        assertEquals(before,set.toJson().toString())
    }
}
