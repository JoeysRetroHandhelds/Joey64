package com.joeysretro.joey64.reports

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SteadyPlayTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun run(fps: Int, hz: Double = 60.0, audio: Int = 0, last: Int = 12,
                    interrupt: Boolean = false): Boolean {
        val play = SteadyPlay()
        for (i in 0..last) play.sample(i * 5000L, i * fps * 5, i * audio.toDouble(),
            if (interrupt && i == 9) 0.0 else hz)
        return play.sustained
    }

    @Test fun rateIsContentNotDisplayAndUnderrunsUseDeltas() {
        for (fps in 46..52) assertTrue(run(fps))
        assertFalse(run(50,50.0))
        assertFalse(run(46,50.0))
        assertTrue(run(45,50.0))
        assertFalse(run(56,59.94))
        assertFalse(run(60,120.0))
        assertFalse(run(50,Double.NaN))
        assertFalse(run(60,audio=14))
        assertTrue(run(60,audio=15))
        assertTrue(run(50,50.0,15))
    }

    @Test fun startupPauseBriefHitchAndSamplingGapAreInsufficient() {
        assertFalse(run(40,last=11))
        assertFalse(run(40,interrupt=true))
        val play = SteadyPlay()
        for (i in 0..18) {
            val offset = if (i >= 12) 30000L else 0L
            val lost = if (i >= 10) 150 else 0
            play.sample(i * 5000L + offset, i * 300 - lost, if (i>=10) 15000.0 else 9000.0,60.0)
        }
        assertFalse(play.sustained)
        val gap = SteadyPlay()
        for (i in 0..12) gap.sample(i*5000L + if (i>=10) 9000L else 0L,i*240,0.0,60.0)
        assertFalse(gap.sustained)
    }

    @Test fun briefRewindOrBackgroundingCannotCompleteAnOtherwiseShortStreak() {
        val s = SessionTracker(File(tmp.root,"open"),File(tmp.root,"pending"),JSONObject()) { false }
        fun mark(i: Int, frames: Int) {
            s.tick(true,frames,frames,i*5000L)
            s.samplePlay(i*5000L,frames,0.0,60.0)
        }
        // Warm up, then 25 seconds at 48 Hz. A rewind fits entirely between the last two ticks.
        for (i in 0..11) mark(i,i*240)
        // Start rewind or background the app immediately after closing the normal interval.
        s.interruptPlay()
        mark(12,11*240+250)
        assertFalse(s.event("quit").optBoolean("steadyPlayIssue"))
        // A full new 30 seconds at low speed must still be eligible.
        for (i in 13..18) mark(i,i*240+10)
        assertTrue(s.event("quit").optBoolean("steadyPlayIssue"))
    }

    @Test fun disabledConsentNoPersistenceAndNoNewUploadFields() {
        val open = File(tmp.root,"open.json")
        val pending = File(tmp.root,"pending")
        val s = SessionTracker(open,pending,JSONObject().put("md5","a".repeat(32))) { false }
        for (i in 0..12) {
            s.tick(true,i*240,i*120,i*5000L)
            s.samplePlay(i*5000L,i*240,0.0,60.0)
        }
        val event=s.event("quit")
        assertTrue(ReportJson.wantsLog(event,false))
        assertFalse(ReportJson.wantsFullLog(event,false))
        assertFalse(ReportJson.session(event,null)!!.has("steadyPlayIssue"))
        s.writeOpen()
        s.finish()
        assertFalse(open.exists())
        assertTrue(pending.listFiles().isNullOrEmpty())
    }

    @Test fun oneExtraExcerptAcrossRetriesDoesNotDisplaceCrashOrOverridePlannedExit() {
        fun slow()=JSONObject().put("steadyPlayIssue",true).put("seconds",60).put("ended","quit")
        val first=slow()
        val second=slow()
        val crash=JSONObject().put("ended","crash")
        val batch=listOf(first,second,crash)
        assertEquals(listOf(first,crash),ReportJson.excerptTargets(batch,false))
        first.put("log","masked")
        assertEquals(listOf(crash),ReportJson.excerptTargets(batch,false))
        assertFalse(ReportJson.wantsLog(slow().put("diagnostics",JSONObject().put("exit","planned")),false))
        assertFalse(ReportJson.wantsLog(slow().put("ended","next"),false))
        assertFalse(ReportJson.wantsLog(slow().put("seconds",59),false))
        assertTrue(ReportJson.wantsFullLog(second,true))
    }
}
