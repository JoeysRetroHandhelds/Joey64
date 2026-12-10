package com.joeysretro.joey64.controls

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PadDevicesTest {
    /** Settings audit 2026-12-10: the RG DDS's retrogame_joypad (484b:1101) reports itself external. */
    @Test fun anbernicPadIsBuiltIn() {
        assertTrue(PadDevices.builtInId(0x484b, 0x1101))
        assertTrue(PadDevices.builtInId(0x2020, 0x0111))
        assertTrue(PadDevices.builtInId(0x2022, 0x3002))
        assertFalse(PadDevices.builtInId(0x045e, 0x028e)) // an Xbox 360 pad
        assertFalse(PadDevices.builtInId(0x484b, 0x1102))
    }
}
