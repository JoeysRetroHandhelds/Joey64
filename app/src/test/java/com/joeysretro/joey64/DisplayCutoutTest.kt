package com.joeysretro.joey64

import android.view.WindowManager.LayoutParams
import org.junit.Assert.assertEquals
import org.junit.Test

class DisplayCutoutTest {
    @Test fun legacyWindowsRespectTheVideoChoice() {
        for (sdk in 29..34) {
            assertEquals(LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES, displayCutoutMode(sdk = sdk))
            assertEquals(LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_NEVER, displayCutoutMode(false, sdk))
        }
    }

    @Test fun edgeToEdgeWindowsUseInsetsForTheSafeArea() {
        for (sdk in 35..36) for (fill in listOf(false, true)) {
            assertEquals(LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS, displayCutoutMode(fill, sdk))
        }
    }
}
