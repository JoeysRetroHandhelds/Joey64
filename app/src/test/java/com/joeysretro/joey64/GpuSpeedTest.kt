package com.joeysretro.joey64

import com.joeysretro.joey64.video.ResStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Auto's speed check (drvspeed mockup 2026-11-15) and the reports' driver list. */
class GpuSpeedTest {
    private class MapStore : GpuTrial.Store {
        val m = HashMap<String, String>()
        override fun get(key: String) = m[key]
        override fun put(key: String, value: String?) { if (value == null) m.remove(key) else m[key] = value }
        override fun keys(): Set<String> = m.keys.toSet()
    }

    private val fps = 60.0
    /** [ms] a frame over [sec] seconds at [speed] of full speed. */
    private fun play(ms: Double, sec: Int, speed: Double = 1.0): GpuSpeed.Measure {
        val frames = (sec * fps * speed).toLong()
        return GpuSpeed.Measure(ms * frames, frames, sec * 1000L, frames)
    }

    @Test fun fastGameNeverTries() {
        val sp = GpuSpeed(MapStore(), "1", "Adreno (TM) 740", 6)
        assertEquals(GpuSpeed.Start.None, sp.start("g", 0, null))
        sp.measure("g", 0, play(8.0, 200))
        assertEquals(GpuSpeed.Verdict.None, sp.judge("g", 0, 0, fps, emptySet()))
    }

    /** A start at 2x on the G615 (its own key) leaves 1x's measures and tries, and the other way round. */
    @Test fun bothKeysOfAGpuAreKept() {
        val st = MapStore(); val gpu = "Mali-G615 MC2"; val high = "$gpu@system"
        GpuSpeed(st, "1", gpu, 3).apply { start("g", 0, null); measure("g", 0, play(16.0, 190)); failed(1, false) }
        GpuSpeed(st, "1", high, 3, 2).apply { start("g", 0, null); measure("g", 0, play(12.0, 60)) }
        GpuSpeed(st, "1", gpu, 3).apply {
            assertEquals(GpuSpeed.Start.None, start("g", 0, null))
            assertEquals(16.0, measure("g", 0)!!.mean, 0.01); assertEquals(mapOf(1 to GpuSpeed.FAILED), tried())
        }
        assertEquals(12.0, GpuSpeed(st, "1", high, 3, 2).measure("g", 0)!!.mean, 0.01)
        GpuSpeed(st, "2", gpu, 3).start("g", 0, null)
        assertEquals(emptySet<String>(), st.keys())
    }

    /** The Upscale hotkey in play: only the stretches at the start's resolution are counted. */
    @Test fun meterCountsTheStartsResolutionOnly() {
        val m = GpuSpeed.Meter("1x")
        fun at(sec: Int, work: Double) = GpuSpeed.Measure(work, sec * 60L, sec * 1000L, sec * 60L)
        m.sample(at(0, 0.0), true, "1x"); m.sample(at(1, 480.0), true, "1x")
        m.cut()                                                              // the hotkey, between two samples
        m.sample(at(2, 1300.0), true, "2x"); m.sample(at(3, 2300.0), true, "2x")
        m.cut()
        m.sample(at(4, 3000.0), true, "1x")                                  // back: starts over, the mixed second isn't in it
        m.sample(at(5, 3480.0), true, "1x"); m.sample(at(6, 9000.0), false, "1x")
        val t = m.take()
        assertEquals(GpuSpeed.Measure(960.0, 120, 2000, 120), t); assertEquals(8.0, t.mean, 0.001)
        assertEquals(0L, m.take().frames)
        val gl = GpuSpeed.Meter(null)                                        // GLideN64 has no step
        gl.sample(at(0, 0.0), true, null); gl.sample(at(1, 600.0), true, null)
        assertEquals(60L, gl.take().frames)
    }

    /** A change of resolution the meter isn't told of (a menu): what's drawn says so, null while the new one waits for its shaders. */
    @Test fun meterGoesByWhatIsDrawn() {
        val m = GpuSpeed.Meter("2x")
        fun at(sec: Int) = GpuSpeed.Measure(sec * 480.0, sec * 60L, sec * 1000L, sec * 60L)
        m.sample(at(0), true, "2x"); m.sample(at(1), true, "2x")
        m.sample(at(2), true, null); m.sample(at(3), true, "4x"); m.sample(at(4), true, "4x"); m.sample(at(5), true, null)
        m.sample(at(6), true, "2x"); m.sample(at(7), true, "2x")
        assertEquals(120L, m.take().frames)
    }

    /** 2x saved, a shader that takes the source size: the start is a 1x one for the chain, the key and the measures. */
    @Test fun aStartHeldAtNativeIsKeptAsNative() {
        val name = "Mali-G615 MC2"; val f = GpuRules.family(0x13B5, name, null)
        assertFalse(GpuRules.tested(f))
        val two = ResStep.of("2")!!; val start = ResStep.atStart(two, null, room = false, sourceSize = true)
        val high = GpuRules.trialKey(name, f, two.whole); val key = GpuRules.trialKey(name, f, start.whole)
        assertEquals(name, key); assertEquals("$name@system", high)
        assertEquals(GpuRules.Driver.MALISX2, GpuRules.chain(f, 35, start.whole).value.first())
        val st = MapStore()
        GpuSpeed(st, "1", key, 3, start.packed).apply {
            start("g", 0, null); measure("g", 0, play(17.0, 190))
            assertEquals(GpuSpeed.Verdict.Next(1), judge("g", 0, 0, fps, emptySet()))
        }
        val asked = GpuSpeed(st, "1", high, 3, two.packed)
        assertNull(asked.measure("g", 0)); assertNull(asked.current())
        assertEquals(GpuSpeed.Verdict.None, asked.judge("g", 0, 0, fps, emptySet()))
    }

    /** 8x saved on a driver with a 128 MB buffer: played at 4x, so kept and judged as 4x, and 8x learns nothing. */
    @Test fun aCappedStartIsKeptUnderWhatItDraws() {
        val f = GpuRules.family(0x5143, "Adreno (TM) 735", "Adreno735v1")
        val asked = ResStep.of("8")!!
        val drawn = GpuRules.effectiveUpscale(asked, f, false, null, 128)
        assertEquals("4x", drawn.option)
        val st = MapStore()
        val sp = GpuSpeed(st, "1", "gpu", 3, asked.packed)
        sp.start("g", 0, null); sp.drawnAt(drawn.packed)
        sp.measure("g", 0, play(17.0, 190))
        assertNull(GpuSpeed(st, "1", "gpu", 3, asked.packed).measure("g", 0))
        assertEquals(17.0, GpuSpeed(st, "1", "gpu", 3, drawn.packed).measure("g", 0)!!.mean, 0.01)
        assertEquals(GpuSpeed.Verdict.None, GpuSpeed(st, "1", "gpu", 3, asked.packed).judge("g", 0, 0, fps, emptySet()))
        assertEquals(GpuSpeed.Verdict.Next(1), sp.judge("g", 0, 0, fps, emptySet()))
    }

    /** 8x passes the driver's check but doesn't fit the memory: the core draws the start at 4x. The meter and the measures follow, so a try ends. */
    @Test fun aStartThatFellBackIsJudged() {
        val st = MapStore(); val four = ResStep.of("4")!!
        /** Three and a bit minutes at [ms] a frame, sampled every second as the game screen does. */
        fun start(level: Int, ms: Double): GpuSpeed.Verdict {
            val sp = GpuSpeed(st, "1", "gpu", 3, 8); val meter = GpuSpeed.Meter("8x")
            val run = sp.start("g", 0, null)
            if (level > 0) assertEquals(level, (run as GpuSpeed.Start.Run).t.level)
            sp.drawnAt(8); sp.startedAt(four, meter)
            for (s in 0..190) meter.sample(GpuSpeed.Measure(s * 60 * ms, s * 60L, s * 1000L, s * 60L), true, "4x")
            sp.measure("g", level, meter.take())
            return sp.judge("g", level, 0, fps, emptySet())
        }
        assertEquals(GpuSpeed.Verdict.Next(1), start(0, 17.0))
        assertEquals(GpuSpeed.Verdict.Kept(1, 0, false), start(1, 10.0))
        assertNull(GpuSpeed(st, "1", "gpu", 3, 8).measure("g", 0))
        assertEquals(17.0, GpuSpeed(st, "1", "gpu", 3, 4).measure("g", 0)!!.mean, 0.01)
    }

    /** The first picture as expected: nothing already counted is lost. A hotkey's resolution isn't the start's. */
    @Test fun anOrdinaryStartKeepsItsMeter() {
        val sp = GpuSpeed(MapStore(), "1", "gpu", 3, 2); val m = GpuSpeed.Meter("2x")
        fun at(sec: Int) = GpuSpeed.Measure(sec * 480.0, sec * 60L, sec * 1000L, sec * 60L)
        m.sample(at(0), true, "2x"); m.sample(at(1), true, "2x")
        sp.startedAt(ResStep.of("2")!!, m)
        m.sample(at(2), true, "2x"); m.sample(at(3), true, "4x"); m.sample(at(4), true, "4x")
        assertEquals(120L, m.take().frames)
    }

    /** Asked for 8x, the good driver draws 8x and the other one 4x: no verdict on the other, but for 8x. */
    @Test fun unevenResolutionsAreNotCompared() {
        for ((goodAt, tryAt) in listOf(8 to 4, 4 to 8)) for (baseline in listOf(false, true)) {
            val st = MapStore()
            fun sp(asked: Int, drawn: Int) = GpuSpeed(st, "1", "gpu", 3, asked).apply { drawnAt(drawn) }
            if (baseline) sp(tryAt, tryAt).measure("g", 0, play(12.0, 100))
            sp(8, goodAt).apply { measure("g", 0, play(17.0, 190)); assertEquals(GpuSpeed.Verdict.Next(1), judge("g", 0, 0, fps, emptySet())) }
            sp(8, tryAt).apply {
                assertTrue(start("g", 0, null) is GpuSpeed.Start.Run); begin(); drew()
                measure("g", 1, play(9.0, 190))
                assertEquals(GpuSpeed.Verdict.Back(1, 0, compared = false), judge("g", 1, 0, fps, emptySet()))
                assertEquals(emptyMap<Int, String>(), tried()); assertNull(current())
            }
            // 8x again: not the same try over and over, the next level gets its turn
            sp(8, goodAt).apply { assertEquals(GpuSpeed.Verdict.Next(2), judge("g", 0, 0, fps, emptySet())); start("g", 0, null); failed(2, false)
                assertEquals(GpuSpeed.Verdict.None, judge("g", 0, 0, fps, emptySet())) }
            // Asked for 4x both draw 4x: level 1 is compared there after all
            sp(4, 4).apply { measure("g", 0, play(17.0, 400, 0.9)); assertEquals(GpuSpeed.Verdict.Next(1), judge("g", 0, 0, fps, emptySet()))
                measure("g", 1, play(9.0, 190)); assertEquals(GpuSpeed.Verdict.Kept(1, 0, false), judge("g", 1, 0, fps, emptySet())) }
        }
    }

    /** Resolution changed between the slow play and the try: back, and compared once the good driver has played at the new one. */
    @Test fun aTryAtAnotherResolutionWaitsForItsBaseline() {
        val st = MapStore()
        GpuSpeed(st, "1", "gpu", 2, 2).apply { measure("g", 0, play(17.0, 190)); assertEquals(GpuSpeed.Verdict.Next(1), judge("g", 0, 0, fps, emptySet())) }
        val four = GpuSpeed(st, "1", "gpu", 2, 4)
        assertTrue(four.start("g", 0, null) is GpuSpeed.Start.Run)
        four.measure("g", 1, play(9.0, 190))
        assertEquals(GpuSpeed.Verdict.Back(1, 0, compared = false), four.judge("g", 1, 0, fps, emptySet()))
        four.measure("g", 0, play(20.0, 190))
        assertEquals(GpuSpeed.Verdict.Next(1), four.judge("g", 0, 0, fps, emptySet()))
        assertEquals(GpuSpeed.Verdict.Kept(1, 0, false), four.judge("g", 1, 0, fps, emptySet()))
    }

    @Test fun slowGameTriesNextKeepsFaster() {
        val st = MapStore()
        val sp = GpuSpeed(st, "1", "gpu", 6)
        sp.start("g", 0, null)
        sp.measure("g", 0, play(16.0, 120))
        assertEquals(GpuSpeed.Verdict.None, sp.judge("g", 0, 0, fps, emptySet()))   // under 3 minutes
        sp.measure("g", 0, play(16.0, 70, 0.9))
        assertEquals(GpuSpeed.Verdict.Next(2), sp.judge("g", 0, 0, fps, setOf(1)))  // level 1 failed the trial: skipped
        // Another game's start isn't the try
        assertEquals(GpuSpeed.Start.None, sp.start("other", 0, null))
        val run = sp.start("g", 0, null) as GpuSpeed.Start.Run
        assertEquals(2, run.t.level)
        sp.begin(); sp.drew()
        sp.measure("g", 2, play(12.0, 190))
        assertEquals(GpuSpeed.Verdict.Kept(2, 0, false), sp.judge("g", 2, 0, fps, emptySet()))
        assertNull(sp.current())
        assertEquals(GpuSpeed.FASTER_KEPT, sp.tried()[2])
        val sum = sp.summary()
        assertEquals(12.0, sum[2]!!, 0.01)
        assertTrue(sum[0]!! > 15.0)
    }

    @Test fun notFasterGoesBack() {
        val sp = GpuSpeed(MapStore(), "1", "gpu", 3)
        sp.measure("g", 0, play(16.5, 200))
        assertEquals(GpuSpeed.Verdict.Next(1), sp.judge("g", 0, 0, fps, emptySet()))
        sp.start("g", 0, null); sp.begin(); sp.drew()
        sp.measure("g", 1, play(16.0, 200))
        assertEquals(GpuSpeed.Verdict.Back(1, 0), sp.judge("g", 1, 0, fps, emptySet()))
        // The rest of the chain gets its turn
        assertEquals(GpuSpeed.Verdict.Next(2), sp.judge("g", 0, 0, fps, emptySet()))
    }

    @Test fun tryEndedForLowMemoryRunsAgain() {
        val sp = GpuSpeed(MapStore(), "1", "gpu", 3)
        sp.measure("g", 0, play(17.0, 200))
        sp.judge("g", 0, 0, fps, emptySet())
        val first = sp.start("g", 0, null); sp.begin()
        assertTrue(first is GpuSpeed.Start.Run)
        assertTrue(sp.start("g", 0, null, memoryKillAt = Long.MAX_VALUE) is GpuSpeed.Start.Run)
        assertEquals(null, sp.tried()[1])
        sp.begin()                                  // a second low-memory end in a row counts
        assertEquals(GpuSpeed.Start.Gone(1, GpuTrial.STOPPED), sp.start("g", 0, null, memoryKillAt = Long.MAX_VALUE))
    }

    @Test fun tryThatDiesIsGone() {
        val sp = GpuSpeed(MapStore(), "1", "gpu", 3)
        sp.measure("g", 0, play(17.0, 200))
        sp.judge("g", 0, 0, fps, emptySet())
        sp.start("g", 0, null); sp.begin()          // the emulator stopped before a picture
        assertEquals(GpuSpeed.Start.Gone(1, GpuTrial.STOPPED), sp.start("g", 0, null))
        assertEquals(GpuSpeed.FAILED, sp.tried()[1])
        assertEquals(GpuSpeed.Start.None, sp.start("g", 0, null))
        // A quit before the load ends doesn't count
        sp.judge("g", 0, 0, fps, emptySet())
        sp.start("g", 0, null); sp.begin(); sp.cancel()
        assertTrue(sp.start("g", 0, null) is GpuSpeed.Start.Run)
    }

    @Test fun tryThatDiesAfterDrawingIsGone() {
        val sp = GpuSpeed(MapStore(), "1", "gpu", 3)
        sp.measure("g", 0, play(17.0, 200)); sp.judge("g", 0, 0, fps, emptySet())
        sp.start("g", 0, null); sp.begin(); sp.drew(); sp.ended()      // a clean session: still the try
        assertTrue(sp.start("g", 0, null) is GpuSpeed.Start.Run)
        sp.begin(); sp.drew(); sp.ended(); sp.again()                   // back from the background, then died
        assertEquals(GpuSpeed.Start.Gone(1, GpuTrial.STOPPED), sp.start("g", 0, null))
        assertEquals(GpuSpeed.FAILED, sp.tried()[1])
    }

    @Test fun measuresPerResolution() {
        val st = MapStore()
        GpuSpeed(st, "1", "gpu", 3, 4).measure("g", 0, play(10.0, 100))
        assertNull(GpuSpeed(st, "1", "gpu", 3, 2).measure("g", 0))
        assertNull(GpuSpeed(st, "1", "gpu", 3).summary()[0])
        assertEquals(10.0, GpuSpeed(st, "1", "gpu", 3, 4).summary()[0]!!, 0.01)
    }

    @Test fun updateStartsTrialOnTheKeptDriver() {
        val st = MapStore()
        GpuTrial(st, "1", "gpu", 4).apply { decide(); keep(2) }
        GpuTrial(st, "2", "gpu", 4).apply { carry(2) }.decide().let { assertEquals(2, it.level); assertTrue(!it.good) }
        // A first install (nothing good before) starts at the chain's first
        GpuTrial(MapStore(), "1", "gpu", 4).apply { carry(2) }.decide().let { assertEquals(0, it.level) }
    }

    @Test fun failedChecksSayGoneOnce() {
        val sp = GpuSpeed(MapStore(), "1", "gpu", 3)
        sp.measure("g", 0, play(17.0, 200)); sp.judge("g", 0, 0, fps, emptySet())
        sp.start("g", 0, null)
        sp.failed(1, true)
        assertEquals(GpuSpeed.Start.Gone(1, ""), sp.start("g", 0, null))
        assertEquals(GpuSpeed.Start.None, sp.start("g", 0, null))
        assertNull(sp.summary()[1])
    }

    @Test fun listPickRunsOnAnyGameKeptUnlessSlower() {
        val sp = GpuSpeed(MapStore(), "1", "gpu", 4)
        val run = sp.start("g", 0, 2) as GpuSpeed.Start.Run
        assertTrue(run.t.fromList)
        assertTrue(sp.start("other", 0, 2) is GpuSpeed.Start.Run)
        sp.begin(); sp.drew()
        sp.measure("other", 2, play(10.0, 200))
        // Nothing on the old driver to compare with: the reports' pick stays
        assertEquals(GpuSpeed.Verdict.Kept(2, 0, true), sp.judge("other", 2, 0, fps, emptySet()))
        // Never asked again once tried
        assertEquals(GpuSpeed.Start.None, sp.start("g", 2, 2))
    }

    @Test fun listPickSlowerHereGoesBack() {
        val sp = GpuSpeed(MapStore(), "1", "gpu", 4)
        sp.measure("g", 0, play(8.0, 100))
        sp.start("g", 0, 1); sp.begin(); sp.drew()
        sp.measure("g", 1, play(9.0, 200))
        assertEquals(GpuSpeed.Verdict.Back(1, 0), sp.judge("g", 1, 0, fps, emptySet()))
    }

    /** A GPU key with an '@' of its own ("Mali-G615 MC2@system"): 1x's summary has 1x's plays, and 2x's only 2x's. */
    /** The reports' list never brings back a driver the trial failed here, nor does a try that was already waiting. */
    @Test fun aFailedDriverIsNotTriedFromTheList() {
        val sp = GpuSpeed(MapStore(), "1", "gpu", 4)
        assertEquals(GpuSpeed.Start.None, sp.start("g", 2, 0, skip = setOf(0)))
        assertTrue(sp.start("g", 2, 1) is GpuSpeed.Start.Run)
        assertEquals(GpuSpeed.Start.None, sp.start("g", 2, 1, skip = setOf(1)))
        assertEquals(GpuSpeed.Start.None, sp.start("g", 2, null))
    }

    @Test fun aRoomRunsTheGoodDriverAndKeepsTheWaitingTry() {
        val st = MapStore(); val sp = GpuSpeed(st, "1", "gpu", 4)
        assertEquals(GpuSpeed.Start.None, sp.start("g", 2, 1, inRoom = true))
        val waiting = sp.start("g", 2, 1); assertTrue(waiting is GpuSpeed.Start.Run)
        val before = st.m.toMap()
        assertEquals(GpuSpeed.Start.None, sp.start("g", 2, null, inRoom = true)); assertEquals(before, st.m)
        assertEquals(waiting, sp.start("g", 2, null))
    }

    @Test fun summaryWithAnAtInTheGpuKey() {
        val st = MapStore(); val high = "Mali-G615 MC2@system"
        val one = GpuSpeed(st, "1", high, 3).apply { measure("g", 0, play(12.0, 60)); measure("g", 1, play(10.0, 60)) }
        val two = GpuSpeed(st, "1", high, 3, 2).apply { measure("g", 0, play(20.0, 60)) }
        assertEquals(setOf(0, 1), one.summary().keys)
        assertEquals(12.0, one.summary()[0]!!, 0.01); assertEquals(10.0, one.summary()[1]!!, 0.01)
        assertEquals(setOf(0), two.summary().keys); assertEquals(20.0, two.summary()[0]!!, 0.01)
    }

    /** Settings' note of the drivers tried is this install's only: gone after an app update, and one saved without an install too. */
    @Test fun noteIsTheInstallsOwn() {
        val saved = GpuSpeed.savedNote("17", "joey64:9.8,system:-")
        assertEquals("joey64:9.8,system:-", GpuSpeed.noteOf(saved, "17"))
        assertEquals("", GpuSpeed.noteOf(saved, "18")); assertEquals("", GpuSpeed.noteOf(saved, "1"))
        assertEquals("", GpuSpeed.noteOf("joey64:9.8,system:-", "17")); assertEquals("", GpuSpeed.noteOf(null, "17"))
    }

    @Test fun newInstallStartsAfresh() {
        val st = MapStore()
        GpuSpeed(st, "1", "gpu", 3).measure("g", 0, play(10.0, 10))
        GpuSpeed(st, "2", "gpu", 3).start("g", 0, null)
        assertTrue(st.keys().none { it.contains("|1|") })
    }

    @Test fun orderKeyAndPick() {
        assertEquals("adreno 750", GpuOrder.key("Turnip Adreno (TM) 750"))
        assertEquals("adreno 750", GpuOrder.key("Adreno (TM) 750"))
        val o = GpuOrder.parse("""{"version":1,"gpus":{"Adreno (TM) 750":["armsx2","nope","turnip"]}}""")
        // the old id armsx2 reads as joey64 (2026-12-15)
        assertEquals(listOf("joey64", "turnip"), o["adreno 750"])
        assertTrue(GpuOrder.parse("""{"version":2,"gpus":{}}""").isEmpty())
        val chain = listOf(GpuRules.Driver.TURNIP, GpuRules.Driver.SYSTEM, GpuRules.Driver.JOEY64)
        assertEquals(2, GpuOrder.pick(listOf("joey64", "turnip"), chain, 0))
        assertNull(GpuOrder.pick(listOf("turnip", "joey64"), chain, 0))
        assertNull(GpuOrder.pick(listOf("joey64"), chain, 2))
        assertEquals(2, GpuOrder.pick(listOf("armsx2"), chain, 0))   // the good one not on the list: the list's pick
        assertNull(GpuOrder.pick(null, chain, 0))
    }
}
