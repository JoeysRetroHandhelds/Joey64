package com.joeysretro.joey64.saves

/** One per game. The caller supplies monotonic time at each play/pause boundary and tick.
 * Ignore time outside active gameplay. Coalesce long stalls, never queue catch-up writes. */
internal class TimedSaveClock(options: SavesOptions) {
    private val interval = options.timedMinutes.takeIf { it in SavesOptions.TIMED_MINUTES }?.times(60_000L) ?: 0L
    private var last: Long? = null
    private var elapsed = 0L

    fun due(nowMs: Long, playing: Boolean, allowed: Boolean, busy: Boolean): Boolean {
        if (!allowed || interval == 0L || nowMs < 0L) {
            last = null
            elapsed = 0L
            return false
        }
        val prior = last
        last = nowMs.takeIf { playing }
        if (prior != null) {
            if (nowMs < prior) elapsed = 0L
            else elapsed += minOf(nowMs - prior, interval - elapsed)
        }
        if (!playing || busy || elapsed < interval) return false
        elapsed = 0L
        return true
    }
}
