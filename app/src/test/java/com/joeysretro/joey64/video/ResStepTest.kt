package com.joeysretro.joey64.video

import com.joeysretro.joey64.GpuRules
import com.joeysretro.joey64.TestWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResStepTest {
    @Test
    fun `the step a start draws at`() {
        val two = ResStep.of("2")!!; val four = ResStep.of("4x")!!
        assertEquals(two, ResStep.atStart(two, null, room = false, sourceSize = false))
        assertEquals(ResStep.NATIVE, ResStep.atStart(two, null, room = false, sourceSize = true))
        assertEquals(four, ResStep.atStart(two, four, room = false, sourceSize = true)) // --es opts wins over the shader
        assertEquals(ResStep.NATIVE, ResStep.atStart(two, four, room = true, sourceSize = false))
    }

    @Test
    fun `the step drawn, as the core packs it`() {
        for (s in ResStep.ALL) assertEquals(s, ResStep.drawn(s.across or (s.down shl 4)))
        assertEquals(null, ResStep.drawn(0))
    }

    private fun video(value: String) = VideoSettings.resolve(mapOf(VideoKey.Resolution to value), null)

    @Test fun elevenStepsWithTheirNames() {
        assertEquals(listOf("1x", "1.5x", "2x", "2.5x", "3x 720p", "3.5x", "4x", "5x 1080p", "6x 1440p", "8x", "9x 4K"), ResStep.ALL.map { it.title })
        assertEquals(listOf("1x", "1x2", "2x", "2x3", "3x", "3x4", "4x", "5x", "6x", "8x", "9x"), ResStep.ALL.map { it.option })
        assertEquals(ResStep.ALL.map { it.value }, VideoChoices.of(VideoKey.Resolution).map { it.value })
        assertEquals(ResStep.ALL, ResStep.ALL.sortedBy { it.samples })
        assertEquals(ResStep.ALL.size, ResStep.ALL.map { it.packed }.toSet().size)
    }

    @Test fun linesAreTheSizeAndTheTopStepsNeedAStrongDevice() {
        assertEquals(listOf("320 × 480", "640 × 480", "640 × 720", "960 × 720", "960 × 960", "1280 × 960", "1600 × 1200", "1920 × 1440",
            "2560 × 1920 · strong devices only", "2880 × 2160 · strong devices only"),
            VideoChoices.of(VideoKey.Resolution).drop(1).map { it.detail(TestWords) })
    }

    @Test fun savedValuesAndCoreOptionsRead() {
        for (s in ResStep.ALL) { assertEquals(s, ResStep.of(s.value)); assertEquals(s, ResStep.of(s.option)); assertEquals(s, ResStep.of(s.label)) }
        assertEquals(49, ResStep.of("7x")!!.samples)
        assertEquals("3x2", ResStep.of("3x2")!!.option)
        for (bad in listOf(null, "", "0", "x", "10", "1.25", "auto")) assertNull(bad, ResStep.of(bad))
        assertEquals(ResStep.NATIVE, video("later").step)
    }

    @Test fun whatTheRenderersGet() {
        fun option(v: String, parallel: Boolean) = VideoApply.of(video(v), parallel).coreOptions
        // Saved before the steps between: the same options.
        for (v in listOf("1", "2", "4", "8")) {
            assertEquals("${v}x", option(v, true)["mupen64plus-parallel-rdp-upscaling"])
            assertEquals(v, option(v, false)["mupen64plus-EnableNativeResFactor"])
        }
        assertEquals("1x2", option("1.5", true)["mupen64plus-parallel-rdp-upscaling"])
        assertEquals("3x4", option("3.5", true)["mupen64plus-parallel-rdp-upscaling"])
        assertEquals("2", option("1.5", false)["mupen64plus-EnableNativeResFactor"]) // GLideN64: whole numbers only
        assertTrue(Picture.autoSharp(ResStep.NATIVE)); assertFalse(Picture.autoSharp(ResStep.of("1.5")!!))
    }

    @Test fun aStepThatDoesNotFitFallsBack() {
        val a830 = GpuRules.family(0x5143, "Adreno (TM) 830", null)
        fun at(value: String, rangeMb: Int, custom: Boolean = false, d: GpuRules.Driver = GpuRules.Driver.SYSTEM) =
            GpuRules.effectiveUpscale(ResStep.of(value)!!, a830, custom, d, rangeMb).value
        fun runs(rangeMb: Int) = ResStep.ALL.filter { at(it.value, rangeMb) == it.value }.map { it.value }
        assertEquals(ResStep.ALL.map { it.value }, runs(2047))
        assertEquals(listOf("1", "1.5", "2", "2.5", "3", "3.5", "4"), runs(128))
        assertEquals(listOf("1", "1.5", "2", "2.5", "3", "3.5", "4", "5"), runs(256))
        for (v in listOf("5", "6", "8", "9")) assertEquals("4", at(v, 128))
        assertEquals("4", at("8", 256)) // as before 5x was there
        assertEquals("8", at("9", 512))
        assertEquals("2", at("3.5", 64))
        assertEquals("8", at("9", 2047, true, GpuRules.Driver.JOEY64))
        assertEquals("4", at("5", 2047, true, GpuRules.Driver.TURNIP))
    }

    @Test fun reportsCarryHalfSteps() {
        assertEquals(1.5, ResStep.of("1x2")!!.number); assertEquals(3.5, ResStep.of("3.5")!!.number); assertEquals(4, ResStep.of("4")!!.number)
    }

    /** 8x asked for, 4x drawn for lack of memory: the pop-up names what is drawn. */
    @Test fun thePopupNamesTheStepDrawn() {
        assertEquals("4x", ResStep.drawn(4 or (4 shl 4))!!.shown("Native"))
        assertEquals("1.5x", ResStep.drawn(1 or (2 shl 4))!!.shown("Native"))
        assertEquals("Native", ResStep.drawn(1 or (1 shl 4))!!.shown("Native"))
    }
}
