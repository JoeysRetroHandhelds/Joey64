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

    @Test fun ordinaryDialogKeepsLabel() {
        assertFalse(centerKeepStepper(450f, 1f))
        assertFalse(centerKeepStepper(320f, 1f))
    }

    @Test fun narrowDialogReservesRoomForArrows() {
        assertTrue(centerKeepStepper(268f, 1f))
        assertTrue(centerKeepStepper(308f, 1f))
        assertTrue(centerKeepStepper(320f, 1.1f))
    }

    @Test fun enlargedGlyphsNeedFixedChipsEvenOnWideScreens() {
        for (width in listOf(268f, 308f, 348f, 450f))
            for (scale in listOf(1.3f, 1.5f, 2f))
                assertTrue(centerKeepStepper(width, scale))
    }
}
