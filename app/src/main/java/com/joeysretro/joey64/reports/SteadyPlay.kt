package com.joeysretro.joey64.reports

import org.json.JSONObject

/** Normal-speed observations only. Ignore gaps, deliberate speed changes and reset counters. */
internal class SteadyPlay {
    private var previous = -1L
    private var first = -1L
    private var lastFrames = 0
    private var lastAudio = 0.0
    private var lastCompiled = -1L
    private var rate = 0.0
    private var slow = 0L
    private var noisy = 0L
    private var hitWindows = 0
    private var observedMs = 0L
    private var expectedFrames = 0.0
    private var observedFrames = 0L
    val lowAverage get() = observedMs >= SessionTracker.MIN_SECONDS * 1000 &&
        observedFrames < expectedFrames * 0.75
    private val startup = Phase()
    private val later = Phase()
    var sustained = false
        private set
    var startupIssue = false
        private set

    private class Phase {
        var ms = 0L
        var audio = 0L
        var peak = 0
        var compiled = false
        var slowMs = 0L
        fun snapshot() = JSONObject().put("ms", ms).put("underruns", audio)
            .put("peakMs", peak).put("compileSeen", compiled).put("slowMs", slowMs)
    }

    private fun resetSeries() {
        slow = 0
        noisy = 0
        hitWindows = 0
    }

    fun interrupt() {
        previous = -1L
        resetSeries()
    }

    fun sample(now: Long, frames: Int, underruns: Double, target: Double,
               hitchMs: Double = 0.0, compiling: Long = -1L) {
        if (first < 0) first = now
        val start = previous
        val elapsed = now - start
        val ran = frames.toLong() - lastFrames
        val missed = underruns - lastAudio
        val valid = frames >= 0 && underruns.isFinite() && underruns >= 0 &&
            (target in 49.0..51.0 || target in 59.0..61.0)
        val continuous = valid && start >= 0 && target == rate && elapsed in 1L..8000L &&
            ran > 0 && missed >= 0 && ran * 1000 <= target * elapsed * 1.1
        val done = if (compiling < 0) -1L else compiling ushr 16
        val compileSeen = compiling >= 0 && ((compiling and 65535L) != 0L || lastCompiled >= 0 && done > lastCompiled)
        previous = if (valid) now else -1L
        lastFrames = frames
        lastAudio = underruns
        lastCompiled = done
        rate = target
        // Count valid stretches across interruptions without including the interruption itself.
        if (continuous) {
            observedMs += elapsed
            expectedFrames += target * elapsed / 1000
            observedFrames += ran
        }
        // A sample straddling 30 s cannot place an individual deadline or underrun in either phase.
        if (!continuous || (start - first < WARM && now - first > WARM)) {
            resetSeries()
            return
        }
        val early = now - first <= WARM
        if (start - first == WARM) resetSeries()
        val phase = if (early) startup else later
        val lagging = ran * 1000 < target * elapsed * 0.92
        phase.ms += elapsed
        if (lagging) phase.slowMs += elapsed
        phase.audio += missed.toLong()
        phase.compiled = phase.compiled || compileSeen
        val hitch = if (hitchMs.isFinite() && hitchMs in 33.0..60000.0) hitchMs.toInt() else 0
        phase.peak = maxOf(phase.peak, hitch)
        slow = if (lagging) slow + elapsed else 0
        noisy = if (missed * 1000 >= elapsed * 3) noisy + elapsed else 0
        hitWindows = if (hitch >= 100) hitWindows + 1 else 0
        if (early) {
            // One initial buffer fill, one compile or one slow frame is not a reason to send.
            if (maxOf(slow, noisy) >= 10000 || hitWindows >= 2) startupIssue = true
        } else if (maxOf(slow, noisy) >= WARM) sustained = true
    }

    fun summary(): JSONObject = JSONObject().put("startup", startup.snapshot()).put("later", later.snapshot())

    companion object {
        private const val WARM = 30000L

        // Never interpolate free-form strings from a stored event. Only attach to a selected masked excerpt.
        fun describe(record: JSONObject?): String {
            if (record == null) return ""
            return buildString {
                for (key in listOf("startup", "later")) {
                    val v = record.optJSONObject(key) ?: continue
                    val ms = v.optLong("ms").coerceIn(0, 86400000)
                    if (ms == 0L) continue
                    append("\n[play $key sampledMs=$ms slowMs=${v.optLong("slowMs").coerceIn(0, ms)}")
                    append(" underruns=${v.optLong("underruns").coerceIn(0, 99999999)}")
                    append(" peakOver33Ms=${v.optInt("peakMs").coerceIn(0, 60000)}")
                    append(" compileObserved=${v.optBoolean("compileSeen")}]")
                }
            }
        }
    }
}
