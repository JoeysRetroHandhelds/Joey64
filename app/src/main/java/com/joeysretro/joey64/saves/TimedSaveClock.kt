package com.joeysretro.joey64.saves

/** One per game. The caller supplies monotonic time at each play/pause boundary and tick.
 * Ignore time outside active gameplay. Coalesce long stalls, never queue catch-up writes. */
internal class TimedSaveClock(options: SavesOptions) {
    private val interval = options.timedMinutes.takeIf { it in SavesOptions.TIMED_MINUTES }?.times(60_000L) ?: 0L
    private var last: Long? = null
    private var elapsed = 0L
    /** When a due save first gave way to a recovery state. */
    private var waitingSince: Long? = null

    /** [nearRecovery]: a recovery state was just taken or is about to be ([RecoverySpacing]). A due save lets it pass,
     * for [MAX_WAIT_MS] at most, so it is never put off for good. */
    fun due(nowMs: Long, playing: Boolean, allowed: Boolean, busy: Boolean, nearRecovery: Boolean = false): Boolean {
        if (!allowed || interval == 0L || nowMs < 0L) {
            last = null
            elapsed = 0L
            waitingSince = null
            return false
        }
        val prior = last
        last = nowMs.takeIf { playing }
        if (prior != null) {
            if (nowMs < prior) { elapsed = 0L; waitingSince = null }
            else elapsed += minOf(nowMs - prior, interval - elapsed)
        }
        if (!playing) waitingSince = null
        if (!playing || busy || elapsed < interval) return false
        if (nearRecovery) {
            val since = waitingSince ?: nowMs.also { waitingSince = it }
            if (nowMs - since < MAX_WAIT_MS) return false
        }
        waitingSince = null
        elapsed = 0L
        return true
    }

    companion object { const val MAX_WAIT_MS = 20_000L }
}

/** Keeps a timed save away from the recovery state, so the game never stops for both captures close together.
 * Both run on the state thread. [done] is told when a recovery state is finished, [next] when the next one is due. */
internal class RecoverySpacing(private val gapMs: Long = GAP_MS) {
    private var doneAt: Long? = null
    private var nextAt: Long? = null

    fun done(nowMs: Long) { doneAt = nowMs }
    fun next(atMs: Long) { nextAt = atMs }

    fun near(nowMs: Long): Boolean {
        val after = doneAt?.let { nowMs - it in 0 until gapMs } ?: false
        // One already due but still queued behind this check counts too, for as long as a gap.
        val before = nextAt?.let { it - nowMs in -gapMs..gapMs } ?: false
        return after || before
    }

    companion object { const val GAP_MS = 5_000L }
}
