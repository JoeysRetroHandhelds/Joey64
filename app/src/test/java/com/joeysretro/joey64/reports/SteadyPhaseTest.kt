package com.joeysretro.joey64.reports

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SteadyPhaseTest {
    @get:Rule val tmp = TemporaryFolder()
    @Test fun oneWaitAfterWarmupEvenWhenFrameWorkIsFast() {
        val s = session()
        s.tick(false, 0, 0, 0)
        s.tick(true, 1680, 840, 30000)
        s.live(2500, false, 0, 0) // May have been during boot.
        fun event(wait: Double): JSONObject {
            s.native(DoubleArray(18).apply { this[16] = 1.0; this[17] = wait }, 18)
            return s.event("quit")
        }
        assertFalse(ReportJson.wantsLog(event(999.0), false))
        val stalled = event(1000.0)
        assertTrue(ReportJson.wantsFullLog(stalled, false))
        assertFalse(ReportJson.session(stalled, null)!!.has("playHang"))
        stalled.put("diagnostics", JSONObject().put("exit", "planned"))
        assertFalse(ReportJson.wantsLog(stalled, false))
    }

    @Test fun lowAverageAcrossInterruptedSeriesUsesEmulationRate() {
        fun play(rate: Double, fps: Int): JSONObject {
            val s = session()
            for (i in 0..4) {
                s.tick(true, i * fps * 5, i * fps * 5 / 2, i * 5000L)
                if (i > 0) s.samplePlay(i * 5000L, i * fps * 5, 0.0, rate)
                s.interruptPlay()
                s.samplePlay(i * 5000L, i * fps * 5, 0.0, rate)
            }
            return s.event("quit")
        }
        val slow = play(60.0, 14)
        assertTrue(slow.getLong("frames") >= SessionTracker.BOOT_FRAMES)
        assertFalse(ReportJson.wantsLog(JSONObject(slow.toString()).apply { remove("lowAverage") }, false))
        assertTrue(ReportJson.wantsLog(slow, false))
        assertFalse(ReportJson.wantsFullLog(slow, false))
        assertFalse(ReportJson.wantsLog(play(0.0, 14), false))
        assertFalse(ReportJson.wantsLog(play(50.0, 40), false))
        assertTrue(ReportJson.wantsLog(play(60.0, 40), false))
        assertFalse(ReportJson.wantsLog(play(60.0, 45), false))
    }
    private fun session(ok: () -> Boolean = {true}) =
        SessionTracker(File(tmp.root,"open"),File(tmp.root,"pending"),JSONObject().put("md5","a".repeat(32)),ok)
    private fun run(s:SessionTracker,last:Int=4) {
        for(i in 0..last){
            s.tick(true,i*240,i*120,i*5000L)
            s.samplePlay(i*5000L,i*240,i*17.0,60.0,if(i==2) 125.0 else 0.0,if(i>=2) 65536 else 0)
        }
    }
    @Test fun shortStartupOnly() {
        val s=session()
        run(s)
        val e=s.event("quit")
        assertTrue(e.optBoolean("startupPlayIssue"))
        assertFalse(e.optBoolean("steadyPlayIssue"))
        assertTrue(ReportJson.wantsLog(e,false))
        assertFalse(ReportJson.wantsFullLog(e,false))
        assertFalse(ReportJson.wantsLog(s.event("next"),false))
        assertFalse(ReportJson.wantsLog(e.put("seconds",19),false))
        s.finish()
        assertEquals(1,File(tmp.root,"pending").listFiles()!!.size)
    }
    @Test fun distinctPhasesAndOnlyMaskedExcerpt() {
        val s=session()
        run(s,12)
        val o=s.event("quit")
        assertTrue(o.optBoolean("startupPlayIssue") && o.optBoolean("steadyPlayIssue"))
        val phases=o.getJSONObject("playPhases")
        phases.getJSONObject("later").put("name","leaked").put("peakMs","leaked")
        assertFalse(ReportJson.session(o,null)!!.has("playPhases"))
        val wire=ReportJson.session(o.put("log","masked"),null)!!
        val raw=ReportJson.unpackLog(wire.getString("log"))
        assertTrue(raw.contains("startup sampledMs=30000 slowMs=30000 underruns=102 peakOver33Ms=125 compileObserved=true"))
        assertTrue(raw.contains("later sampledMs=30000 slowMs=30000 underruns=102 peakOver33Ms=0 compileObserved=false"))
        assertFalse(raw.contains("leaked") || wire.has("startupPlayIssue") || wire.has("logId"))
    }
    @Test fun singleFillOrCompilesAloneAreInsufficient() {
        val p=SteadyPlay()
        for(i in 0..6) p.sample(i*5000L,i*250,if(i==0)0.0 else 400.0,50.0,if(i==1)200.0 else 0.0,1)
        assertFalse(p.startupIssue)
        assertTrue(p.summary().getJSONObject("startup").getBoolean("compileSeen"))
    }
    @Test fun peakOnlyDoesNotImplyCompilation() {
        val p=SteadyPlay()
        for(i in 0..4) p.sample(i*5000L,i*300,0.0,60.0,135.0)
        assertTrue(p.startupIssue)
        assertFalse(p.summary().getJSONObject("startup").getBoolean("compileSeen"))
    }
    @Test fun noiseOnlyAndRevocation() {
        var allowed=true
        val s=session {allowed}
        for(i in 0..4){
            s.tick(true,i*300,i*150,i*5000L)
            s.samplePlay(i*5000L,i*300,i*15.0,60.0)
        }
        assertTrue(s.event("quit").optBoolean("startupPlayIssue"))
        allowed=false
        s.writeOpen()
        s.finish()
        assertFalse(File(tmp.root,"open").exists())
        assertTrue(File(tmp.root,"pending").listFiles().isNullOrEmpty())
    }
    @Test fun gapsAndBoundaryDoNotInventAttribution() {
        val p=SteadyPlay()
        p.sample(0,0,0.0,60.0)
        p.sample(5000,200,200.0,60.0,300.0)
        p.interrupt()
        p.sample(10000,400,400.0,60.0,300.0)
        p.sample(15000,600,600.0,60.0,300.0)
        p.sample(28000,1200,630.0,60.0)
        p.sample(33000,1400,660.0,60.0,1000.0,3)
        assertFalse(p.startupIssue)
        assertEquals(10000,p.summary().getJSONObject("startup").getInt("ms"))
        assertEquals(0,p.summary().getJSONObject("later").getInt("ms"))
    }
    @Test fun oneExtraAcrossBothPhasesAndRetries() {
        val s=session()
        run(s,4)
        val a=s.event("quit")
        val b=JSONObject().put("ended","quit").put("seconds",90).put("steadyPlayIssue",true)
        assertEquals(listOf(a),ReportJson.excerptTargets(listOf(a,b),false))
        a.put("log","masked")
        assertTrue(ReportJson.excerptTargets(listOf(b,a),false).isEmpty())
        assertFalse(ReportJson.wantsLog(b.put("diagnostics",JSONObject().put("background",true)),false))
    }
}
