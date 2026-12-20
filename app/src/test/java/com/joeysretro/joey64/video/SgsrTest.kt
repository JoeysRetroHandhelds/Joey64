package com.joeysretro.joey64.video

import org.junit.Assert.assertEquals
import org.junit.Test

class SgsrTest {
    @Test fun stableChoicesAndDefault() {
        assertEquals(listOf("off", "cas", "fsr", "sgsr"), VideoChoices.sharpen.map { it.value })
        for (parallel in listOf(true, false)) {
            assertEquals(0, VideoSettings(emptyMap()).sharpenMode(parallel))
            for ((value, id) in mapOf("off" to 0, "cas" to 1, "fsr" to 2, "unknown" to 0)) {
                assertEquals(id, VideoSettings(mapOf(VideoKey.Sharpen to value)).sharpenMode(parallel))
            }
        }
    }

    @Test fun onlyOnVulkanWithoutAPreset() {
        val settings = VideoSettings(mapOf(VideoKey.Sharpen to "sgsr", VideoKey.Resolution to "2"))
        assertEquals(3, settings.sharpenMode(true))
        assertEquals(0, settings.sharpenMode(false))
        assertEquals("2", settings[VideoKey.Resolution])
        assertEquals(50, settings.int(VideoKey.SharpenStrength))
        val preset = VideoSettings(settings.values + (VideoKey.Shader to "slang:test.slangp"))
        assertEquals(0, preset.sharpenMode(true))
        assertEquals("sgsr", preset[VideoKey.Sharpen])
        assertEquals(3, VideoSettings(preset.values - VideoKey.Shader).sharpenMode(true))
    }
}
