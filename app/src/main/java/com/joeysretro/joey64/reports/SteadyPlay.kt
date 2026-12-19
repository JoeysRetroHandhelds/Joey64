package com.joeysretro.joey64.reports

/** Local evidence only. Ignore startup and require a continuous run of bad normal-speed samples.
 * Baseline both ends of every interval to exclude transitions, stalls in sampling and counter resets. */
internal class SteadyPlay {
    private var previous = -1L
    private var lastFrames = 0
    private var lastAudio = 0.0
    private var rate = 0.0
    private var warm = 0L
    private var slow = 0L
    private var noisy = 0L
    var sustained = false
        private set

    // Invalidate the interval even when both periodic samples fall outside a brief pause.
    // Completed warmup and any already established issue still belong to this session.
    fun interrupt() {
        previous = -1L
        slow = 0
        noisy = 0
    }

    fun sample(now: Long, frames: Int, underruns: Double, target: Double) {
        if (sustained) return
        val elapsed = now - previous
        val ran = frames.toLong() - lastFrames
        val missed = underruns - lastAudio
        val valid = frames >= 0 && underruns.isFinite() && underruns >= 0 &&
            (target in 49.0..51.0 || target in 59.0..61.0)
        val continuous = valid && previous >= 0 && target == rate && elapsed in 1L..8000L &&
            ran > 0 && missed >= 0 && ran * 1000 <= target * elapsed * 1.1
        previous = if (valid) now else -1L
        lastFrames = frames
        lastAudio = underruns
        rate = target
        if (!continuous || warm < 30000L) {
            if (continuous) warm += elapsed
            slow = 0
            noisy = 0
            return
        }
        slow = if (ran * 1000 < target * elapsed * 0.92) slow + elapsed else 0
        noisy = if (missed * 1000 >= elapsed * 3) noisy + elapsed else 0
        sustained = maxOf(slow, noisy) >= 30000L
    }
}
