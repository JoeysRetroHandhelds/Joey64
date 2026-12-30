package com.joeysretro.joey64.video

import com.joeysretro.joey64.GpuRules
import com.joeysretro.joey64.GpuRules.Driver
import com.joeysretro.joey64.GpuRules.Vendor
import com.joeysretro.joey64.TestWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Resolution's steps above what a GPU and its driver can draw: greyed, and said wherever one is saved. */
class ResTopTest {
    private val words = TestWords
    private fun s(v: String) = ResStep.of(v)!!
    private fun kept(vendor: Vendor, model: Int, mb: Int, vararg ids: String, auto: String? = null, whole: Int = 1) =
        ResTop.Kept(auto, whole, ids.associateWith { ResTop.Gpu(vendor, model, mb) })
    private fun greyed(h: ResTop.Here?) = ResStep.ALL.filter { !ResTop.open(h, it.value, "1") }.map { it.value }

    @Test fun adreno750DoesNotShareFallbacksAcrossChains() {
        val four = kept(Vendor.ADRENO, 750, 128, "turnip", "joey64", "system", auto = "joey64", whole = 4)
        assertEquals("turnip", ResTop.driverFor(four, "auto", s("3.5")))
        assertEquals("joey64", ResTop.driverFor(four, "auto", s("4")))
        val fell = four.copy(autoId = "system")
        assertEquals("system", ResTop.driverFor(fell, "auto", s("4")))
        assertEquals("turnip", ResTop.driverFor(fell, "auto", s("2")))
        assertEquals("joey64", ResTop.driverFor(fell.copy(autoPacked = 2), "auto", s("4")))
    }

    @Test fun nothingIsGreyedBeforeADriverWasSeen() {
        for (pick in listOf("auto", "system", Driver.JOEY64.id, "user:abc", "bundled")) assertNull(ResTop.of(ResTop.Kept(), pick))
        // Seen with another driver, or without a range: still not known.
        assertNull(ResTop.of(kept(Vendor.ADRENO, 740, 128, Driver.JOEY64.id), "system"))
        assertNull(ResTop.of(kept(Vendor.ADRENO, 740, 0, Driver.JOEY64.id), Driver.JOEY64.id))
        assertEquals(emptyList<String>(), greyed(null))
        assertNull(ResTop.detail(words, null, "8", "8"))
        assertEquals("8x", ResTop.value(words, null, "8", "8x"))
    }

    @Test fun adreno6xxAnd7xxStopAt4x() {
        for (m in listOf(610, 613, 650, 710, 722, 735, 740)) for (id in listOf("system", Driver.JOEY64.id, "user:abc")) {
            val h = ResTop.of(kept(Vendor.ADRENO, m, 128, id), id)!!
            assertEquals("$m $id", "4x", h.top.label)
            assertEquals("$m $id", listOf("5", "6", "8", "9"), greyed(h))
            assertFalse("$m $id", h.byDriver)
        }
    }

    @Test fun autoUsesTheDriverItRuns() {
        val a740 = ResTop.of(kept(Vendor.ADRENO, 740, 128, Driver.JOEY64.id, auto = Driver.JOEY64.id, whole = 4), "auto")!!
        assertEquals("4x", a740.top.label)
        // Auto moved to another driver on this device: that one counts, at every step.
        val moved = kept(Vendor.ADRENO, 740, 128, "turnip", auto = "turnip", whole = 2)
        assertEquals("turnip", ResTop.driverFor(moved, "auto", s("8")))
        assertEquals(listOf("5", "6", "8", "9"), greyed(ResTop.of(moved, "auto")))
        // The G615 runs malisx2 at 1x and the phone's driver above: a play at 1x says nothing about 8x.
        val g615 = kept(Vendor.MALI, 615, 128, Driver.MALISX2.id, auto = Driver.MALISX2.id, whole = 1)
        assertEquals("system", ResTop.driverFor(g615, "auto", s("8")))
        assertNull(ResTop.of(g615, "auto"))
    }

    @Test fun adreno8xxGoesByTheDriver() {
        assertNull(ResTop.of(kept(Vendor.ADRENO, 830, 2047, "system", auto = "system"), "auto"))
        assertNull(ResTop.of(kept(Vendor.ADRENO, 830, 2047, "system"), "system"))
        val other = ResTop.of(kept(Vendor.ADRENO, 830, 2047, "turnip"), "turnip")!!
        assertEquals("4x", other.top.label); assertTrue(other.byDriver)
        assertEquals("This GPU driver goes up to 4x.", ResTop.note(words, other, "2"))
        assertEquals("2560 × 1920 · not possible with this GPU driver", ResTop.detail(words, other, "8", "2"))
        assertEquals("8x is set, but this GPU driver goes up to 4x. Games play at 4x.", ResTop.note(words, other, "8"))
        val ours = ResTop.of(kept(Vendor.ADRENO, 830, 2047, Driver.JOEY64.id), Driver.JOEY64.id)!!
        assertEquals("8x", ours.top.label); assertTrue(ours.byDriver)
        assertEquals(listOf("9"), greyed(ours))
        assertTrue(ResTop.of(kept(Vendor.ADRENO, 830, 2047, "user:abc"), "user:abc")!!.byDriver)
    }

    @Test fun aSaved8xSaysWhatItPlaysAt() {
        val h = ResTop.of(kept(Vendor.ADRENO, 740, 128, Driver.JOEY64.id, auto = Driver.JOEY64.id), "auto")!!
        assertEquals("8x, plays at 4x", ResTop.value(words, h, "8", "8x"))
        assertEquals("8x is set, but this GPU goes up to 4x. Games play at 4x.", ResTop.note(words, h, "8"))
        assertEquals("2560 × 1920 · set, plays at 4x", ResTop.detail(words, h, "8", "8"))
        assertEquals("1600 × 1200 · not possible on this GPU", ResTop.detail(words, h, "5", "8"))
        assertNull(ResTop.detail(words, h, "4", "8"))
        // Its row stays open, so focus lands on it; the others above the top don't.
        assertTrue(ResTop.open(h, "8", "8")); assertFalse(ResTop.open(h, "9", "8")); assertTrue(ResTop.open(h, "4", "8"))
        // A step it can do: only how far the GPU goes.
        assertEquals("4x", ResTop.value(words, h, "4", "4x"))
        assertEquals("This GPU goes up to 4x.", ResTop.note(words, h, "4"))
        // A shader that plays the game at Native: no word of 4x.
        assertEquals("This GPU goes up to 4x.", ResTop.note(words, h, "8", plays = false))
        assertEquals("2560 × 1920 · not possible on this GPU", ResTop.detail(words, h, "8", "8", plays = false))
    }

    @Test fun aGamesOwnResolutionIsRead() {
        val h = ResTop.of(kept(Vendor.ADRENO, 740, 128, Driver.JOEY64.id, auto = Driver.JOEY64.id), "auto")!!
        val global = mapOf(VideoKey.Resolution to "4")
        val game = VideoSettings.resolve(global, mapOf(VideoKey.Resolution to "8"))
        assertEquals("8x, plays at 4x", ResTop.value(words, h, game[VideoKey.Resolution], "8x"))
        assertEquals("4x", ResTop.value(words, h, VideoSettings.resolve(global, null)[VideoKey.Resolution], "4x"))
        // A game with its own driver goes by that one.
        val own = VideoSettings.resolve(global, mapOf(VideoKey.Driver to "system"))
        assertNull(ResTop.of(kept(Vendor.ADRENO, 740, 128, Driver.JOEY64.id, auto = Driver.JOEY64.id), own[VideoKey.Driver]))
    }

    @Test fun g52AndG57GoTo5xAndPlayHigherStepsAt4x() {
        for (m in listOf(52, 57)) {
            val h = ResTop.of(kept(Vendor.MALI, m, 256, "system", auto = "system"), "auto")!!
            assertEquals("5x", h.top.label)
            assertEquals(listOf("6", "8", "9"), greyed(h))
            assertEquals("5x", ResTop.value(words, h, "5", "5x"))
            assertEquals("8x, plays at 4x", ResTop.value(words, h, "8", "8x"))
            assertEquals("8x is set, but this GPU goes up to 5x. Games play at 4x.", ResTop.note(words, h, "8"))
        }
    }

    /** The Resolution hotkey's list ends at the same step the pages name, and what plays is what the start is capped to. */
    @Test fun theHotkeyStopsAtTheSameStep() {
        fun last(v: Vendor, m: Int, custom: Boolean, d: Driver?, mb: Int) = ResTop.highest(GpuRules.Family(v, m, ""), custom, d, mb).label
        assertEquals("4x", last(Vendor.ADRENO, 740, true, Driver.JOEY64, 128))
        assertEquals("5x", last(Vendor.MALI, 57, false, null, 256))
        assertEquals("9x", last(Vendor.MALI, 615, false, null, 4095))
        assertEquals("4x", last(Vendor.ADRENO, 830, true, null, 2047))
        val k = kept(Vendor.ADRENO, 740, 128, Driver.JOEY64.id)
        for (st in ResStep.ALL) assertEquals(GpuRules.effectiveUpscale(st, GpuRules.Family(Vendor.ADRENO, 740, ""), true, Driver.JOEY64, 128), ResTop.plays(k, Driver.JOEY64.id, st))
    }

    /** Over a game its own driver counts, on the settings page the saved one: Driver changed without a restart, both ways round. */
    @Test fun overAGameTheRunningDriverCounts() {
        val f830 = GpuRules.Family(Vendor.ADRENO, 830, "")
        val k = kept(Vendor.ADRENO, 830, 2047, "system", "turnip", auto = "system")
        // Plays on Turnip, Driver now the system's.
        val turnip = ResTop.of(k, ResTop.Running(f830, true, Driver.TURNIP, 2047))!!
        assertNull(ResTop.of(k, "system"))
        assertEquals(listOf("5", "6", "8", "9"), greyed(turnip))
        assertEquals("This GPU driver goes up to 4x.", ResTop.note(words, turnip, "2"))
        // Plays on the system driver, Driver now Turnip.
        assertNull(ResTop.of(k, ResTop.Running(f830, false, null, 2047)))
        assertEquals(listOf("5", "6", "8", "9"), greyed(ResTop.of(k, "turnip")))
        // A driver of the user's own.
        assertEquals("4x", ResTop.of(k, ResTop.Running(f830, true, null, 2047))!!.top.label)
    }

    @Test fun overAGameTheGpuIsNamedOnlyWhenNoDriverGoesFurther() {
        val f740 = GpuRules.Family(Vendor.ADRENO, 740, "")
        val gpu = ResTop.of(kept(Vendor.ADRENO, 740, 128, "system", Driver.JOEY64.id), ResTop.Running(f740, true, Driver.JOEY64, 128))!!
        assertFalse(gpu.byDriver); assertEquals("This GPU goes up to 4x.", ResTop.note(words, gpu, "4"))
        // The G615 at 1x on a driver with a smaller range than the system's.
        val k = ResTop.Kept(Driver.MALISX2.id, 1, mapOf(Driver.MALISX2.id to ResTop.Gpu(Vendor.MALI, 615, 128), "system" to ResTop.Gpu(Vendor.MALI, 615, 4095)))
        val mali = ResTop.of(k, ResTop.Running(GpuRules.Family(Vendor.MALI, 615, ""), true, Driver.MALISX2, 128))!!
        assertEquals("4x", mali.top.label); assertTrue(mali.byDriver)
        assertNull(ResTop.of(k, "auto"))
    }

    @Test fun bothSentencesGoInOneBox() {
        assertEquals("Up to 4x. Slow at 4x.", ResTop.join("Up to 4x.", "Slow at 4x."))
        assertEquals("最高 4x。较慢。", ResTop.join("最高 4x。", "较慢。"))
        assertEquals("Slow at 4x.", ResTop.join(null, "Slow at 4x.")); assertEquals("Up to 4x.", ResTop.join("Up to 4x.", null)); assertNull(ResTop.join(null, null))
    }

    /** Settings and the panel over a game draw this one box; a GPU with every step open still gets its speed warning. */
    @Test fun theBoxHasTheSpeedWarningWithOrWithoutATop() {
        val g57 = ResTop.of(kept(Vendor.MALI, 57, 256, "system"), "system")!!
        val top = ResTop.note(words, g57, "3"); val slow = words.get(com.joeysretro.joey64.R.string.resnote_from, "2.5x")
        assertEquals("$top $slow", ResTop.box(words, g57, "3", true, ResNote.from("2.5")))
        assertTrue(slow, "2.5x" in slow)
        assertEquals("G615: no top, still slow from 5x", words.get(com.joeysretro.joey64.R.string.resnote_from, "5x"), ResTop.box(words, null, "9", true, ResNote.from("5")))
        assertEquals("740: only how far it goes", top, ResTop.box(words, g57, "3", true, null))
        assertNull(ResTop.box(words, null, "3", true, null))
    }

    @Test fun theKeptFileReadsBack() {
        val k = ResTop.Kept("turnip", 4, mapOf("turnip" to ResTop.Gpu(Vendor.ADRENO, 740, 128), "user:a|b" to ResTop.Gpu(Vendor.ADRENO, 740, 128)))
        assertEquals(k, ResTop.parse(ResTop.write(k)))
        assertEquals(ResTop.Kept(), ResTop.parse(""))
        assertEquals(ResTop.Kept(), ResTop.parse("auto|x|system\nnonsense\nADRENO|740|128|\nOTHERS|1|2|system"))
    }

    /** Global's list over a game with its own Resolution goes by Global's driver, every other one by the running game's. */
    @Test fun aGlobalPickTheGameHidesGoesByGlobalsDriver() {
        val own = mapOf(VideoKey.Resolution to "4", VideoKey.Driver to "turnip")
        assertFalse(ResTop.played(global = true, own = own))
        assertTrue(ResTop.played(global = false, own = own))
        assertTrue(ResTop.played(global = true, own = own - VideoKey.Resolution))
        assertTrue(ResTop.played(global = true, own = null))
    }
}
