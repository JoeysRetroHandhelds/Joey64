package com.joeysretro.joey64.launcher.screens

import android.view.KeyEvent
import com.joeysretro.joey64.launcher.components.popupConsumesPad
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeepStepperTest {
    @Test fun onlyTheOptedInPickerLetsBothShoulderEdgesReachTheRow() {
        for (code in listOf(KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1)) {
            assertTrue(popupConsumesPad(code, true, false))
            assertFalse(popupConsumesPad(code, true, true))
        }
        for (code in listOf(KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2)) {
            assertTrue(popupConsumesPad(code, true, true))
        }
        assertFalse(popupConsumesPad(KeyEvent.KEYCODE_DPAD_LEFT, false, true))
    }
}
