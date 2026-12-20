package com.joeysretro.joey64.launcher.screens

import org.junit.Assert.assertEquals
import org.junit.Test
import com.joeysretro.joey64.video.GameCrop
import com.joeysretro.joey64.video.VideoKey
import com.joeysretro.joey64.video.VideoSettings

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

    @Test fun waveRaceFocusRestoresDefaultButChoosingOffClearsItImmediately() {
        val initial = VideoSettings(emptyMap())
        for (code in listOf("NWRE", "NWRP", "NWRJ")) {
            val edges = requireNotNull(GameCrop.edges(code, initial)).toList()
            val other = panelPreview(code, initial, VideoKey.Crop, "4", false)
            assertEquals(null, GameCrop.edges(code, other))
            assertEquals(4, GameCrop.of(code, other))
            val focus = panelPreview(code, initial, VideoKey.Crop, "0", false)
            assertEquals(edges, GameCrop.edges(code, focus)?.toList())
            val off = panelPreview(code, initial, VideoKey.Crop, "0", true)
            assertEquals(null, GameCrop.edges(code, off))
            assertEquals(0, GameCrop.of(code, off))
            assertEquals(edges, GameCrop.edges(code, initial)?.toList())
        }
    }

    @Test fun zoomPreviewSetsAsideEdgesAndSwitchingBackUsesTheGameDefault() {
        val initial = VideoSettings(mapOf(VideoKey.Zoom to "85"))
        val zoom = panelPreview("NWRE", initial, VideoKey.CropHow, "zoom", false)
        assertEquals(null, GameCrop.edges("NWRE", zoom))
        assertEquals(85, GameCrop.zoomOf(zoom))
        val back = panelPreview("NWRE", zoom, VideoKey.CropHow, "crop", true)
        assertEquals(GameCrop.edges("NWRE", initial)?.toList(), GameCrop.edges("NWRE", back)?.toList())
        assertEquals(null, GameCrop.edges(null, back))
    }

    @Test fun explicitGlobalOffAndExactAreNotAutomatic() {
        val off = VideoSettings(mapOf(VideoKey.Crop to "0"))
        assertEquals(null, GameCrop.edges("NWRE", panelPreview("NWRE", off, VideoKey.Crop, "0", false)))
        val exact = panelPreview("NWRE", off, VideoKey.Crop, "7%", true)
        assertEquals(168, GameCrop.tenthsOf(GameCrop.value("NWRE", exact)))
        assertEquals(null, GameCrop.edges("NWRE", exact))
    }

    @Test fun lateGameLookupDistinguishesFocusFromExplicitOff() {
        val initial = VideoSettings(emptyMap())
        val focus = panelPreview(null, initial, VideoKey.Crop, "0", false)
        val off = panelPreview(null, initial, VideoKey.Crop, "0", true)
        val thin = panelPreview(null, initial, VideoKey.Crop, "4", false)
        assertEquals(listOf(56, 200, 68, 210), GameCrop.edges("NWRE", focus)?.toList())
        assertEquals(null, GameCrop.edges("NWRE", off))
        assertEquals(4, GameCrop.of("NWRE", thin))
    }
}
