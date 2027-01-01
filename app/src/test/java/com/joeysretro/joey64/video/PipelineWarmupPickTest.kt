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
                     auto: Driver = Driver.SYSTEM, chain: List<Driver> = chain830, tested: Boolean = true,
                     firstThen: String? = null, family: Family = a830, fell: Boolean = false) =
        PipelineWarmup.warmDriver(id, failed, autoRan, auto, chain, tested, true, sdk, firstThen, family, fell)

    // The game screen's rule (MainActivity: autoInstead), to compare against.
    private fun gameRuns(id: String, failed: Map<String, String>, autoRan: String?, auto: Driver): Driver =
        if (failed[id] == null) Driver.byId(id)!! else GpuRules.insteadOf(id, autoRan, auto, chain830)

    @Test fun adreno750WarmsTheStartDriver() {
        val f = Family(Vendor.ADRENO, 750, "Adreno 750")
        fun warm(step: String, id: String? = null, failed: Map<String, String> = emptyMap(), ran: String? = null): Driver {
            val scale = ResStep.of(step)!!.whole
            val auto = GpuRules.autoDriver(f, scale).value
            return pick(id, failed, ran, auto = auto, chain = GpuRules.chain(f, 35, scale).value,
                tested = GpuRules.tested(f), firstThen = auto.id, family = f, fell = ran != null)
        }
        assertEquals(Driver.JOEY64, warm("1"))
        assertEquals(Driver.JOEY64, warm("2"))
        assertEquals(Driver.JOEY64, warm("3.5"))
        assertEquals(Driver.JOEY64, warm("4"))
        assertEquals(Driver.TURNIP, warm("4", "turnip"))
        assertEquals(Driver.TURNIP, warm("4", "joey64", mapOf("joey64" to "failed")))
        assertEquals(Driver.TURNIP, warm("4", ran = "turnip"))
        assertEquals(Driver.TURNIP, warm("2", "turnip"))
    }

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

    @Test fun removedDriverWarmsAsAuto() {
        for (sdk in listOf(34, 35)) {
            val drivers = GpuRules.chain(g615, sdk).value
            assertEquals(drivers.first(), pick("panvk", sdk = sdk, chain = drivers, family = g615))
        }
        val g68 = Family(Vendor.MALI, 68, "Mali-G68 MC4"); val chain = GpuRules.chain(g68, 36).value
        assertEquals(Driver.SYSTEM, pick("panvk", autoRan = "system", sdk = 36, chain = chain, tested = false, firstThen = "system", family = g68))
        assertEquals(Driver.SYSTEM, pick(null, autoRan = "panvk", sdk = 36, chain = chain, tested = false, firstThen = "system", family = g68))
        assertEquals(Driver.SYSTEM, pick("malisx2", mapOf("malisx2" to "load"), "panvk", 36, chain = chain, tested = false, firstThen = "system", family = g68))
        assertEquals(PipelineWarmup.ranField("system", "system"), PipelineWarmup.ranField("panvk", "system"))
        assertEquals("malisx2", PipelineWarmup.ranField("malisx2", "system"))
    }

    @Test fun autoIsUnchanged() {
        // Tested GPU: the chain's first, whatever Auto last ran.
        assertEquals(chain830.first(), pick(null, autoRan = "turnip"))
        // Untested: the driver the trial moved to when it is in the chain, else the chain's first.
        assertEquals(Driver.TURNIP, pick(null, autoRan = "turnip", tested = false, firstThen = chain830.first().id))
        assertEquals(chain830.first(), pick(null, autoRan = "panvk", tested = false))
        // A failure noted for a pick doesn't touch Auto.
        assertEquals(chain830.first(), pick(null, failed = mapOf("turnip" to "load"), autoRan = "joey64"))
    }

    /** A tested GPU whose first driver failed on this install warms the one the trial moved to, whatever Settings' failed picks say. */
    @Test fun aFallBackIsWarmed() {
        val g52 = Family(Vendor.MALI, 52, "Mali-G52 MC2"); val chain = GpuRules.chain(g52, 34).value
        assertEquals(listOf(Driver.SYSTEM, Driver.MALISX2), chain.take(2))
        fun auto(ran: String?, fell: Boolean) = pick(null, autoRan = ran, sdk = 34, chain = chain, firstThen = "system", family = g52, fell = fell)
        assertEquals(Driver.MALISX2, auto("malisx2", true))
        // Left from an earlier install: our pick again.
        assertEquals(Driver.SYSTEM, auto("malisx2", false))
        // Nothing that isn't a step of the chain.
        assertEquals(Driver.SYSTEM, auto("system", true))
        assertEquals(Driver.SYSTEM, auto("panvk", true))
        assertEquals(Driver.SYSTEM, auto(null, true))
        // A pick in Settings is still the pick.
        assertEquals(Driver.JOEY64, pick("joey64", autoRan = "turnip", firstThen = "system", fell = true))
    }

    /** The first driver's finished run doesn't stand for the one the trial fell back to; that one's run does, once. */
    @Test fun aFallBackIsWarmedOnce() {
        fun key(driver: String?, fell: Boolean) = "123|auto|auto|2|${PipelineWarmup.ranField(driver, "system", fell)}|sys|r|-"
        fun done(kept: String, now: String) = PipelineWarmup.doneLine("$kept uuid 0 900 ok", now) { true }
        val first = PipelineWarmup.keptKey(key(null, false), tested = true, ran = "system")
        assertEquals(true, done(first, key("system", false)))
        // A driver left from an earlier install isn't read on a tested GPU.
        assertEquals(true, done(first, key("malisx2", false)))
        assertEquals(false, done(first, key("malisx2", true)))
        val fell = PipelineWarmup.keptKey(key("malisx2", true), tested = true, ran = "malisx2")
        assertEquals(true, done(fell, key("malisx2", true)))
        assertEquals(false, done(fell, key("system", false)))
        assertEquals("-", PipelineWarmup.ranField("system", "system", true))
    }

    /** An update brings a new first pick: the driver that was only the first pick then isn't warmed, as the game drops it. */
    @Test fun anUpdatesNewFirstPickIsWarmed() {
        val a710 = Family(Vendor.ADRENO, 710, "Adreno 710")
        val chain = GpuRules.chain(a710, 34).value
        assertEquals(Driver.JOEY64, chain.first())
        fun game(ran: String?, first: String?) =
            GpuRules.carryOver(Driver.byId(ran), first, a710)?.takeIf { it in chain } ?: chain.first()
        assertEquals(Driver.JOEY64, pick(null, autoRan = "turnip", chain = chain, tested = false, firstThen = "turnip", family = a710))
        // The trial had stepped down from that first pick: it stays.
        assertEquals(Driver.SYSTEM, pick(null, autoRan = "system", chain = chain, tested = false, firstThen = "turnip", family = a710))
        for (ran in listOf(null, "turnip", "joey64", "system")) for (first in listOf(null, "turnip", "joey64", "system"))
            assertEquals("ran $ran, first $first", game(ran, first), pick(null, autoRan = ran, chain = chain, tested = false, firstThen = first, family = a710))
    }

    /** After that update the warm-up runs once: neither the next library visit nor the first game start asks for it again. */
    @Test fun anUpdatesNewFirstPickIsWarmedOnce() {
        fun key(driver: String?, first: String?) = "123|auto|auto|2|${PipelineWarmup.ranField(driver, first)}|sys|r|-"
        val kept = PipelineWarmup.keptKey(key("turnip", "turnip"), tested = false, ran = "joey64")
        val line = "$kept uuid 0 900 ok"
        assertEquals(true, PipelineWarmup.doneLine(line, key("turnip", "turnip")) { true })
        assertEquals(true, PipelineWarmup.doneLine(line, key("joey64", "joey64")) { true })
        // The trial stepping down from the new first pick is another driver: warmed.
        assertEquals(false, PipelineWarmup.doneLine(line, key("turnip", "joey64")) { true })
        assertEquals(false, PipelineWarmup.doneLine(line, key("system", "joey64")) { true })
        assertEquals("-", PipelineWarmup.ranField(null, null))
        assertEquals("turnip", PipelineWarmup.ranField("turnip", null))
    }

    /**
     * An update brought a new first pick and the player picked a driver by hand: that start says nothing about Auto, so the
     * `device` prefs keep both of Auto's entries as they were. With only driver_first moved on, the warm-up running for this
     * start read as another setup's, and Auto later kept the old first pick as if the trial had moved there.
     */
    @Test fun aPickedDriversStartLeavesAutosPairAlone() {
        fun key(driver: String?, first: String?) = "123|auto|malisx2|2|${PipelineWarmup.ranField(driver, first)}|sys|r|-"
        assertEquals(true, PipelineWarmup.sameSetup(key("system", "system"), key("system", "system")))
        assertEquals(false, PipelineWarmup.sameSetup(key("system", "malisx2"), key("system", "system")))
        val src = java.io.File("src/main/java/com/joeysretro/joey64/MainActivity.kt").readText().replace("\r\n", "\n")
        val auto = src.substringAfter("prefs.putString(\"driver\", when {").substringBefore("\n        }\n")
        assertEquals(true, "prefs.putString(\"driver_first\"" in auto)
        assertEquals(1, Regex("prefs\\.putString\\(\"driver_first\"").findAll(src).count())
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
            var top = minOf(8, GpuRules.upscaleTop(f, custom, d).value) // 8x was the top then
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
                val got = GpuRules.effectiveUpscale(ResStep.of("$req")!!, f, cd.first, cd.second, range).whole
                assertEquals("$f $cd $range ${req}x", old(req, f, cd.first, cd.second, range), got)
                if (req == 8) assertEquals("$f $cd $range", want8, got)
            }
        }
    }
}
