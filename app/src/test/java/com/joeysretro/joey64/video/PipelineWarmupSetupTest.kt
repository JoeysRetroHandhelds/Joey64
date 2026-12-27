package com.joeysretro.joey64.video

import com.joeysretro.joey64.GpuRules
import com.joeysretro.joey64.GpuRules.Driver
import com.joeysretro.joey64.GpuRules.Family
import com.joeysretro.joey64.GpuRules.Vendor
import com.joeysretro.joey64.video.PipelineWarmup.Call
import com.joeysretro.joey64.video.PipelineWarmup.Picked
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A warm-up belongs to one setup: a start waits only for its own, and a result line is for the driver that was built. */
class PipelineWarmupSetupTest {
    private val g52 = Family(Vendor.MALI, 52, "Mali-G52")
    private val chain = GpuRules.chain(g52, 33).value
    private val now = 1_000_000L

    private fun picked(driver: String = "auto", scale: String = "1", ran: String? = null, first: String? = null, fell: Boolean = false, failed: String? = null) =
        Picked("7", "auto", driver, ResStep.of(scale)!!, ran, first, fell, failed)
    private fun Picked.k(stamp: String = "r") = key("sys", stamp)
    /** The progress line as the service writes it, read back. */
    private fun line(key: String, driver: String = "system", own: PipelineWarmup.Own? = null) =
        PipelineWarmup.parseProgress("42 $now 3 89 $driver 1 1000 0 0 ${own ?: "-"} $key", now)!!
    private fun call(key: String, start: Picked, rule: String? = null) = PipelineWarmup.call(line(key), true, rule, start.k())
    private fun driver(p: Picked) = p.driver(p.driver.takeIf { it != "auto" }, Driver.SYSTEM, chain, true, true, 33, g52)

    @Test fun theLineCarriesItsKey() {
        val k = picked().k(); val own = PipelineWarmup.Own("auto", "auto", "2", true)
        assertEquals(k, line(k).key); assertEquals(null, line(k).own)
        assertEquals(own, line(k, own = own).own); assertEquals(k, line(k, own = own).key)
        assertEquals(null, PipelineWarmup.parseProgress("42 $now 3 89 system 1 1000 0 0", now)!!.key)
    }

    /** Auto on both sides, but the start fell back to malisx2 while the phone's driver was being prepared for. */
    @Test fun aFallBackDoesNotWaitForTheDriverBefore() {
        val before = picked(ran = "system", first = "system"); val after = picked(ran = "malisx2", first = "system", fell = true)
        assertEquals(Driver.SYSTEM, driver(before)); assertEquals(Driver.MALISX2, driver(after))
        val kept = PipelineWarmup.keptKey(before.k(), true, "system")
        for (k in listOf(before.k(), kept)) assertEquals(k, Call.STALE, call(k, after))
        for (k in listOf(before.k(), kept)) assertEquals(k, Call.WAIT, call(k, before))
        // Its own is waited for, and so is the first driver's once that one works again.
        assertEquals(Call.WAIT, call(PipelineWarmup.keptKey(after.k(), true, "malisx2"), after))
        assertEquals(Call.STALE, call(after.k(), before))
    }

    @Test fun aSettingChangedByHandDoesNotWaitForTheOneBefore() {
        assertEquals(Call.STALE, call(picked("system").k(), picked("malisx2")))
        assertEquals(Call.STALE, call(picked("system").k(), picked()))
        assertEquals(Call.STALE, call(picked(scale = "1").k(), picked(scale = "2")))
        assertEquals(Call.STALE, call(picked("malisx2").k(), picked("malisx2", failed = GpuRules.withFailedPick(null, "7", "malisx2", "load"))))
        assertEquals(Call.WAIT, call(picked("malisx2").k(), picked("malisx2")))
    }

    /** What still counts as the same setup: other lists, and a GPU we don't test whose first game has run since. */
    @Test fun theSameSetupIsStillWaitedFor() {
        assertEquals(Call.WAIT, call(picked().k("before"), picked()))
        val first = PipelineWarmup.keptKey(picked().k(), false, "system")
        assertEquals(Call.WAIT, call(first, picked()))
        assertTrue(PipelineWarmup.sameSetup(first, picked(ran = "system").k()))
        assertFalse(PipelineWarmup.sameSetup(first, picked(ran = "malisx2").k()))
        // A line without a key says nothing.
        assertFalse(PipelineWarmup.sameSetup(null, picked().k())); assertFalse(PipelineWarmup.sameSetup("-", picked().k()))
    }

    /** The rule game's own driver: Auto's fall-back doesn't matter to it, the resolution does. */
    @Test fun theSecondWarmUp() {
        fun second(k: String, start: Picked) = PipelineWarmup.call(line("$k|1f").copy(second = true), true, "system", start.k())
        assertEquals(Call.WAIT, second(picked().k(), picked(ran = "panvk", first = "malisx2", fell = true)))
        assertEquals(Call.STALE, second(picked(scale = "2").k(), picked()))
        assertEquals(Call.OTHER, PipelineWarmup.call(line(picked().k()), true, "system", picked().k()))
        assertEquals(Call.OTHER, PipelineWarmup.call(line(picked().k(), own = PipelineWarmup.Own("auto", "auto", "2", false)), true, null, picked().k()))
    }

    /** The driver is changed in Settings after the run has read them: what it builds and what its result line says stay one setup. */
    @Test fun aChangeWhileItStartsKeepsKeyAndDriverTogether() {
        var settings = picked("system")
        val run = settings
        settings = picked("malisx2")
        val built = driver(run)
        val done = "${PipelineWarmup.keptKey(run.k(), true, built.id)} 0123 0 900 ok"
        assertEquals(Driver.SYSTEM, built)
        assertTrue(PipelineWarmup.doneLine(done, picked("system").k()) { true })
        assertFalse(PipelineWarmup.doneLine(done, settings.k()) { true })
        assertNotEquals(built, driver(settings))
    }

    /** The service reads the settings once: neither the store nor the device prefs again after its key. */
    @Test fun theServiceReadsTheSettingsOnce() {
        val src = java.io.File("src/main/java/com/joeysretro/joey64/video/PipelineWarmup.kt").readText()
        val service = src.substring(src.indexOf("open class PipelineWarmupService"))
        assertEquals(1, Regex("PipelineWarmup\\.picked\\(").findAll(service).count())
        for (again in listOf("VideoStore(", "getSharedPreferences(", "lastUpdateTime", "PipelineWarmup.warmDriver(")) assertFalse(again, again in service)
    }

    /** The old run ends while its stop is on the way: nothing is started in that service until the stop is through. */
    @Test fun noReplacementWhileTheOldOnesStopIsOnItsWay() {
        var now = 0L; val up = java.util.concurrent.atomic.AtomicBoolean(true)
        val atStop = java.util.concurrent.CountDownLatch(1); val go = java.util.concurrent.CountDownLatch(1)
        var ended = ""
        val s = PipelineWarmup.Stopping()
        val watcher = Thread {
            s.watch({ now }, { up.get() }, object : PipelineWarmup.Stopping.Acts {
                override fun ended(ms: Long, stopped: Boolean) { ended = "stopped=$stopped" }
                override fun stop() { atStop.countDown(); go.await() }
                override fun kill() { ended = "killed" }
            }) { now += PipelineWarmup.CHECKPOINT_GRACE_MS }
        }.apply { start() }
        assertTrue(atStop.await(5, java.util.concurrent.TimeUnit.SECONDS))
        assertFalse(s.over(alive = true))
        up.set(false)
        assertFalse(s.over(alive = false)) // the process is gone, its stop isn't
        go.countDown(); watcher.join(5_000)
        assertEquals("stopped=true", ended); assertTrue(s.over(alive = false)); assertFalse(s.over(alive = true))
    }

    /** However the watcher ends, it is through: at the checkpoint, by the kill, or broken off. */
    @Test fun theWatcherAlwaysEnds() {
        fun run(alive: () -> Boolean, onStop: () -> Unit = {}): Pair<PipelineWarmup.Stopping, String> {
            var now = 0L; var end = "none"; val s = PipelineWarmup.Stopping()
            assertFalse(s.over(alive = false))
            try {
                s.watch({ now }, alive, object : PipelineWarmup.Stopping.Acts {
                    override fun ended(ms: Long, stopped: Boolean) { end = "ended" }
                    override fun stop() = onStop()
                    override fun kill() { end = "killed" }
                }) { now += 500 }
            } catch (_: IllegalStateException) { end = "broken" }
            return s to end
        }
        for ((r, want) in listOf(run({ false }) to "ended", run({ true }) to "killed", run({ true }) { throw IllegalStateException() } to "broken")) {
            assertEquals(want, r.second); assertTrue(want, r.first.over(alive = false))
        }
        assertTrue(PipelineWarmup.Stopping().apply { none() }.over(alive = false))
    }
}
