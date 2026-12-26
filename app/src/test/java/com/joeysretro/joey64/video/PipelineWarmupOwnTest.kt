package com.joeysretro.joey64.video

import com.joeysretro.joey64.video.PipelineWarmup.Own
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The setups games run at besides Global's (PipelineWarmup.Own): their lines, how many are kept, whose run is done. */
class PipelineWarmupOwnTest {
    private val pack = Own("auto", "auto", "2", true)
    private val plain = Own("parallel", "malisx2", "1.5", false)

    @Test fun lineAndBack() {
        for (o in listOf(pack, plain)) assertEquals(o, Own.of(o.toString()))
        assertEquals("auto|auto|2|pack", pack.toString())
    }

    @Test fun brokenLinesAreNone() {
        for (l in listOf(null, "", "auto|auto|2", "auto||2|pack", "auto|a b|2|-", "auto|auto|2|pack|x")) assertNull(l, Own.of(l))
    }

    @Test fun theSamePlayBeforeItsPackIsKnown() {
        assertEquals(Own("auto", "auto", "2", false), pack.base())
        assertEquals(plain, plain.base())
    }

    @Test fun lastRunFirstAndNoMoreThanKept() {
        var kept = emptyList<Own>()
        for (i in 1..PipelineWarmup.OWN_KEPT + 2) kept = PipelineWarmup.withOwn(kept, Own("auto", "auto", "$i", false))
        assertEquals(PipelineWarmup.OWN_KEPT, kept.size)
        assertEquals("${PipelineWarmup.OWN_KEPT + 2}", kept.first().step)
        val again = PipelineWarmup.withOwn(kept, kept.last())
        assertEquals(kept.last(), again.first()); assertEquals(kept.size, again.size)
    }

    @Test fun oneResultLineASetup() {
        val a = "1|auto|auto|2|-|s|0||pack"; val b = "1|auto|auto|1|-|s|0||own"
        var lines = PipelineWarmup.withOwnDone(emptyList(), "$a none -8 10 x")
        lines = PipelineWarmup.withOwnDone(lines, "$b abc 0 10 x")
        lines = PipelineWarmup.withOwnDone(lines, "$a abc 0 12 x")
        assertEquals(listOf("$b abc 0 10 x", "$a abc 0 12 x"), lines)
        assertTrue(lines.any { PipelineWarmup.doneLine(it, a) { true } })
        assertFalse(lines.any { PipelineWarmup.doneLine(it, "2|auto|auto|2|-|s|0||pack") { true } })
    }

    @Test fun theProgressLineSaysWhose() {
        val now = 1_000_000L
        assertEquals(pack, PipelineWarmup.parseProgress("42 $now 3 89 malisx2 2 1000 0 0 $pack", now)!!.own)
        assertNull(PipelineWarmup.parseProgress("42 $now 3 89 malisx2 2 1000 0 0", now)!!.own)
    }

    private fun video(vararg v: Pair<VideoKey, String>) = VideoSettings.resolve(mapOf(*v), null)

    @Test fun whatTheSettingsHold() {
        val all = mapOf(VideoKey.Resolution to "2")
        val global = VideoSettings.resolve(all, null)
        val own1 = VideoSettings.resolve(all, mapOf(VideoKey.Resolution to "1"))
        val same = VideoSettings.resolve(all, mapOf(VideoKey.Resolution to "2"))
        val gl = VideoSettings.resolve(all, mapOf(VideoKey.Renderer to "gliden64"))
        // The pack's comes first, a game set to what Global has and one on GLideN64 need nothing, two games alike are one.
        val got = PipelineWarmup.savedOwn(global, listOf(own1, same, gl, own1), packs = true)
        assertEquals(listOf(true, false), got.map { it.pack })
        assertEquals(listOf(global.step.value, own1.step.value), got.map { it.step })
        assertEquals(1, PipelineWarmup.savedOwn(global, listOf(own1), packs = false).size)
        assertTrue(PipelineWarmup.savedOwn(global, emptyList(), packs = false).isEmpty())
    }

    @Test fun packsOffNeedNoPackRun() {
        assertTrue(PipelineWarmup.savedOwn(video(VideoKey.TexPack to "off"), emptyList(), packs = true).isEmpty())
    }

    @Test fun nothingForADriverTheUserAdded() {
        val v = video(VideoKey.Driver to UserDriver.PREFIX + "abc")
        assertNull(PipelineWarmup.ownOf(v, v.step, pack = true))
    }

    @Test fun aRuleDriverOnlyWithEverythingOnAuto() {
        val auto = video(); val picked = video(VideoKey.Driver to "malisx2")
        assertEquals("panvk", PipelineWarmup.ownOf(auto, auto.step, false, "panvk")!!.driver)
        assertEquals("malisx2", PipelineWarmup.ownOf(picked, picked.step, false, "panvk")!!.driver)
    }
}
