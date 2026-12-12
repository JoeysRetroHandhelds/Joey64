package com.joeysretro.joey64.launcher.screens

import org.junit.Assert.assertEquals
import org.junit.Test

/** Crop edges' preview (CropPopups.previewKept) keeps what display_opts.h cutOf / zoomCut keep. */
class CropPreviewTest {
    private val none = FloatArray(4)

    @Test fun zoomOnAWideScreenKeepsTheSides() {
        val k = previewKept(none, 0, 118, 16f / 9f)
        assertEquals(0f, k[0], 1e-5f); assertEquals(0f, k[2], 1e-5f)
        assertEquals(0.18f / 1.18f / 2, k[1], 1e-5f); assertEquals(k[1], k[3], 1e-6f)
    }

    @Test fun zoomOnA43ScreenCutsEveryEdge() {
        val k = previewKept(none, 0, 120, 4f / 3f)
        for (e in k) assertEquals(0.2f / 1.2f / 2, e, 1e-5f)
    }

    @Test fun zoomSmallerCutsNothing() {
        for (e in previewKept(FloatArray(4), 192, 85, 16f / 9f)) assertEquals(0f, e, 0f) // Crop set aside, nothing cut
    }

    @Test fun zoomOffAndCrop() {
        for (e in previewKept(none, 0, 100, 16f / 9f)) assertEquals(0f, e, 0f)
        for (e in previewKept(none, 192, 100, 16f / 9f)) assertEquals(0.08f, e, 1e-5f) // 8% each edge
    }

    @Test fun cropComesOffWhatTheTrimLeaves() {
        val trim = floatArrayOf(0.1f, 0.1f, 0.1f, 0.1f)
        val k = previewKept(trim, 240, 100, 16f / 9f) // 10% of the 80% left
        assertEquals(0.18f, k[0], 1e-5f)
    }
}
