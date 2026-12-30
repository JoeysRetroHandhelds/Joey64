package com.joeysretro.joey64.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageInputTest {
    @Test fun nativePresetFitsItsInputWithoutStretchingThePanel() {
        assertEquals(320 to 240, PageInput.size(640, 480, true))
        assertEquals(320 to 180, PageInput.size(1920, 1080, true))
        assertEquals(240 to 240, PageInput.size(1080, 1080, true))
        assertEquals(135 to 240, PageInput.size(1080, 1920, true))
    }

    @Test fun regularShaderLimitsUploadAndNeverEnlargesSmallPanels() {
        assertEquals(640 to 480, PageInput.size(640, 480, false))
        assertEquals(1280 to 720, PageInput.size(3840, 2160, false))
        assertEquals(1080 to 1080, PageInput.size(1920, 1920, false))
        for (native in listOf(false, true)) {
            assertEquals(150 to 90, PageInput.size(150, 90, native))
            val (w, h) = PageInput.size(1, 4000, native)
            assertTrue(w == 1 && h in 1..1080)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun detachedWindowHasNoTexture() { PageInput.size(0, 0, false) }
}
