package com.joeysretro.joey64.video

import com.joeysretro.joey64.GpuRules
import com.joeysretro.joey64.GpuRules.Driver
import com.joeysretro.joey64.GpuRules.Family
import com.joeysretro.joey64.GpuRules.Vendor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** The warm-up builds for the driver and scale the game screen will run (scaling Mobile 09 and 10). */
class PipelineWarmupPickTest {
    private val a830 = Family(Vendor.ADRENO, 830, "Adreno 830")
    private val a722 = Family(Vendor.ADRENO, 722, "Adreno 722")
    private val g615 = Family(Vendor.MALI, 615, "Mali-G615")
    private val chain830 = GpuRules.chain(a830, 35, 8).value

    private fun pick(id: String?, failed: Map<String, String> = emptyMap(), autoRan: String? = null, sdk: Int = 35,
                     auto: Driver = Driver.SYSTEM, chain: List<Driver> = chain830, tested: Boolean = true) =
        PipelineWarmup.warmDriver(id, failed, autoRan, auto, chain, tested, true, sdk)

    // The game screen's rule (MainActivity: autoInstead), to compare against.
    private fun gameRuns(id: String, failed: Map<String, String>, autoRan: String?, auto: Driver): Driver =
        if (failed[id] == null) Driver.byId(id)!! else Driver.byId(autoRan)?.takeIf { it.id != id } ?: auto

    @Test fun pickThatWorksIsWarmed() {
        assertEquals(Driver.TURNIP, pick("turnip"))
        assertEquals(Driver.JOEY64, pick("joey64"))
    }

    @Test fun failedPickWarmsWhatTheGameRuns() {
        for (autoRan in listOf(null, "system", "joey64", "turnip")) {
            val failed = mapOf("turnip" to "load")
            assertEquals("autoRan=$autoRan", gameRuns("turnip", failed, autoRan, Driver.SYSTEM), pick("turnip", failed, autoRan))
            assertNotEquals(Driver.TURNIP, pick("turnip", failed, autoRan))
        }
    }

    @Test fun blockedPickIsNotWarmed() {
        // PanVK needs Android 15: at 34 it never loads, so the game runs Auto's (MainActivity notes it as an OS failure).
        assertEquals(Driver.SYSTEM, pick("panvk", sdk = 34, chain = GpuRules.chain(g615, 34).value))
        assertEquals(Driver.PANVK, pick("panvk", sdk = 35, chain = GpuRules.chain(g615, 35).value))
    }

    @Test fun autoIsUnchanged() {
        // Tested GPU: the chain's first, whatever Auto last ran.
        assertEquals(chain830.first(), pick(null, autoRan = "turnip"))
        // Untested: the driver Auto last ran here when it is in the chain, else the chain's first.
        assertEquals(Driver.TURNIP, pick(null, autoRan = "turnip", tested = false))
        assertEquals(chain830.first(), pick(null, autoRan = "panvk", tested = false))
        // A failure noted for a pick doesn't touch Auto.
        assertEquals(chain830.first(), pick(null, failed = mapOf("turnip" to "load"), autoRan = "joey64"))
    }

    @Test fun failureChangesTheKey() {
        val install = "123"
        assertEquals("-", PipelineWarmup.failedKey(null, install))
        assertEquals("turnip:load", PipelineWarmup.failedKey(GpuRules.withFailedPick(null, install, "turnip", "load"), install))
        // Another install's notes don't count (an update clears them, as MainActivity reads them).
        assertEquals("-", PipelineWarmup.failedKey(GpuRules.withFailedPick(null, "99", "turnip", "load"), install))
    }

    @Test fun scaleIsWhatGameplayRuns() {
        // requested, family, custom, driver, range MB -> scale (MainActivity.capUpscaling's cap before the patch)
        fun old(req: Int, f: Family, custom: Boolean, d: Driver?, range: Int): Int {
            var top = GpuRules.upscaleTop(f, custom, d).value
            if (range > 0) while (top > 1 && 8 * top * top > range) top /= 2
            return minOf(req, top)
        }
        val rows = listOf(
            Triple(a830, false to Driver.SYSTEM, 2047) to 8, Triple(a830, true to Driver.JOEY64, 2047) to 8,
            Triple(a830, true to Driver.TURNIP, 2047) to 4, Triple(a830, false to Driver.SYSTEM, 511) to 4,
            Triple(a830, false to Driver.SYSTEM, 512) to 8, Triple(a830, false to Driver.SYSTEM, 128) to 4,
            Triple(a722, true to Driver.JOEY64, 128) to 4, Triple(a722, false to Driver.SYSTEM, 128) to 4,
            Triple(g615, true to Driver.MALISX2, 2047) to 8, Triple(g615, false to Driver.SYSTEM, 0) to 8)
        for ((r, want8) in rows) {
            val (f, cd, range) = r
            for (req in listOf(1, 2, 4, 8)) {
                val got = GpuRules.effectiveUpscale(req, f, cd.first, cd.second, range)
                assertEquals("$f $cd $range ${req}x", old(req, f, cd.first, cd.second, range), got)
                if (req == 8) assertEquals("$f $cd $range", want8, got)
            }
        }
    }
}
