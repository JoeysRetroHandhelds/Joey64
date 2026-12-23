package com.joeysretro.joey64.reports

/**
 * The game-side freeze check (crash capture audit 2026-12-09, gap 1): the N64 game locks up while the emulator runs on
 * (the same picture, frame after frame). It has to be sure before it calls a play frozen, because a frozen play gets no
 * Auto save state on quit (the last good one is kept), so it is strict: a play is FROZEN only when every one of these
 * holds over one unbroken stretch of normal play:
 *
 *  1. Still: no new picture (the core repeated the last VI origin every frame) for [STILL_S] seconds of play at the
 *     game's own speed, counted both in emulated frames ([STILL_S] x the game's rate) and in wall time. Paused, the pause
 *     menu and the background run no frames and don't count; fast-forward, slow motion, rewind, frame advance, a
 *     netplay catch-up, a state load, a reset or changed cheats start the stretch over.
 *  2. Quiet: the game read no controller in that stretch (a static title, pause or menu screen polls the pads every
 *     frame; a locked-up game, or one waiting in its idle loop for a thread that died, doesn't).
 *  3. One loop: the CPU's PC, sampled once a frame (where the frame's VI event found it, core joey64_cpu_probe), sat
 *     in at most [TOP_LINES] 64-byte stretches of code for [LOOP_SHARE] of the frames (a load that keeps the screen still
 *     runs code all over: copying, decompressing).
 *  4. Ignored: the player pressed buttons [MIN_PRESSES] times or more in it, the first at least [PRESS_WAIT_S] seconds
 *     before the call, and none of them got a picture or a read.
 *
 * A stretch that is still for [STILL_S] seconds without all of that is only a suspicion: logged once (FREEZE?) with
 * which checks failed, and the session sends its log (stillMaxSeconds), but it ends and saves as normal.
 * 64DD disks only ever reach the suspicion (their loads wait on the disk drive). Pure: unit tested (FreezeCheckTest).
 */
class FreezeCheck(private val fps: Double, private val certainAllowed: Boolean = true) {

    /** One poll's numbers from the host (NativeBridge.freezeProbe), all since the poll before. */
    data class Sample(
        val frames: Long,          // frames at normal speed
        val skipped: Long,         // frames at another speed (fast-forward, slow motion, rewind, frame advance, catch-up)
        val pictures: Long,        // new pictures in the counted frames
        val readFrames: Long,      // counted frames in which the game read a controller
        val presses: Long,         // button presses (a button going down) from the player
        val disturbed: Long,       // state loads, resets, cheat changes
        val pcSamples: Long,       // frames with a PC sample (0: the core can't say)
        val pcLines: Map<Long, Long> = emptyMap(), // 64-byte line address -> samples
        val pcOther: Long = 0,     // samples past the lines the host keeps
        val viIgnored: Long = 0,   // frames ending with a VI interrupt waiting while the CPU takes no interrupts
        val audioFrames: Long = 0, // audio frames the game made
    )

    /** What [feed] has to say: a line for the log, once each. */
    sealed class Event {
        abstract val line: String
        data class Suspect(override val line: String) : Event()
        data class Frozen(override val line: String) : Event()
        data class Over(override val line: String) : Event()
    }

    // The still stretch: no new picture at normal speed.
    private var stillFrames = 0L
    private var stillMs = 0L
    // The quiet stretch: still, and no controller read, nothing changed the game's state; the evidence is gathered over it.
    private var quietFrames = 0L
    private var quietMs = 0L
    private var presses = 0L
    private var firstPressMs = -1L // quietMs when the first press came
    private var pcSamples = 0L
    private val pcLines = HashMap<Long, Long>()
    private var pcOther = 0L
    private var viIgnored = 0L
    private var audioFrames = 0L

    private var suspected = false

    /** Sure the game is locked up now (until a picture, a read or a state change). */
    var frozen = false
        private set

    /** The longest still stretch (ms) and the longest frozen one, for the session's numbers. */
    var stillMaxMs = 0L
        private set
    var frozenMaxMs = 0L
        private set

    /** How long the picture has been still now (ms). */
    val stillNowMs get() = stillMs

    /** How long the picture has been still with no controller read now (ms): the game screen holds the recovery state back. */
    val quietNowMs get() = quietMs

    /**
     * One poll: [s], over [wallMs] of wall time, [counting] when the game screen was playing at normal speed through it as
     * far as it knows (in front, no menu, not paused by a hotkey). Returns a line to log, or null.
     */
    fun feed(s: Sample, wallMs: Long, counting: Boolean): Event? {
        var event: Event? = null
        val broken = s.skipped > 0 || s.disturbed > 0
        if (broken || s.pictures > 0) {
            event = end(if (s.pictures > 0) "a new picture" else if (s.disturbed > 0) "the game's state changed" else "play at another speed")
            stillFrames = 0; stillMs = 0; suspected = false
            resetQuiet()
            return event
        }
        if (s.frames <= 0) return null // paused, in the menu or the background: nothing ran, nothing counts
        stillFrames += s.frames
        if (counting) stillMs += wallMs
        if (s.readFrames > 0) {
            event = end("the game read a controller")
            resetQuiet()
        } else {
            quietFrames += s.frames
            if (counting) quietMs += wallMs
            if (s.presses > 0) { if (firstPressMs < 0) firstPressMs = quietMs; presses += s.presses }
            pcSamples += s.pcSamples
            for ((k, v) in s.pcLines) pcLines[k] = (pcLines[k] ?: 0) + v
            pcOther += s.pcOther
            viIgnored += s.viIgnored
            audioFrames += s.audioFrames
        }
        stillMaxMs = maxOf(stillMaxMs, stillMs)
        if (frozen) { frozenMaxMs = maxOf(frozenMaxMs, quietMs); return event }
        if (!longEnough(stillFrames, stillMs)) return event
        val why = notSure()
        if (why.isEmpty()) {
            frozen = true
            frozenMaxMs = maxOf(frozenMaxMs, quietMs)
            return Event.Frozen("FROZEN: ${evidence()}")
        }
        if (!suspected) {
            suspected = true
            return Event.Suspect("FREEZE?: the same picture for ${stillMs / 1000} s at full speed (${stillFrames} frames), not sure it's a freeze: " +
                why.joinToString("; ") + " | ${evidence()}")
        }
        return event
    }

    private fun longEnough(frames: Long, ms: Long) = frames >= STILL_S * fps && ms >= STILL_S * 1000

    /** The checks that failed, as words; empty when it's sure. */
    private fun notSure(): List<String> {
        val no = mutableListOf<String>()
        if (!certainAllowed) no += "a 64DD disk (its loads wait on the drive)"
        if (!longEnough(quietFrames, quietMs)) no += "the game read a controller ${quietMs / 1000} s ago"
        if (pcSamples <= 0) no += "no PC samples from the core"
        else if (!oneLoop()) no += "the CPU ran code in many places (${placesText()})"
        if (presses < MIN_PRESSES) no += "$presses presses (at least $MIN_PRESSES needed)"
        else if (quietMs - firstPressMs < PRESS_WAIT_S * 1000) no += "the first press only ${(quietMs - firstPressMs) / 1000} s ago"
        return no
    }

    /** The PC samples sat in [TOP_LINES] 64-byte stretches or fewer for [LOOP_SHARE] of the frames. */
    private fun oneLoop(): Boolean {
        if (pcSamples < quietFrames * LOOP_SHARE) return false // most frames had no sample
        val top = pcLines.values.sortedDescending().take(TOP_LINES).sum()
        return top >= pcSamples * LOOP_SHARE
    }

    private fun placesText(): String {
        val top = pcLines.entries.sortedByDescending { it.value }.take(TOP_LINES)
        val share = if (pcSamples > 0) top.sumOf { it.value } * 100 / pcSamples else 0
        return "$share% of $pcSamples samples in the top ${top.size} of ${pcLines.size + (if (pcOther > 0) 1 else 0)}${if (pcOther > 0) "+" else ""} places: " +
            top.joinToString(", ") { "0x%08x %d%%".format(it.key, it.value * 100 / maxOf(1, pcSamples)) }
    }

    private fun evidence(): String {
        val secs = maxOf(1L, quietMs / 1000)
        return "the same picture for ${stillMs / 1000} s at full speed ($stillFrames frames), no controller read for ${quietMs / 1000} s, " +
            "$presses presses changed nothing" + (if (firstPressMs >= 0) " (first ${(quietMs - firstPressMs) / 1000} s ago)" else "") +
            ", PC: " + (if (pcSamples > 0) placesText() else "no samples") +
            ", a VI interrupt waiting with interrupts off in ${if (quietFrames > 0) viIgnored * 100 / quietFrames else 0}% of frames" +
            ", audio ${audioFrames / secs} frames/s"
    }

    private fun end(why: String): Event? {
        val e = if (frozen) Event.Over("FROZEN over: $why after ${quietMs / 1000} s") else null
        frozen = false
        return e
    }

    private fun resetQuiet() {
        quietFrames = 0; quietMs = 0; presses = 0; firstPressMs = -1
        pcSamples = 0; pcLines.clear(); pcOther = 0; viIgnored = 0; audioFrames = 0
    }

    companion object {
        /** Seconds still before a freeze is even suspected: a Perfect Dark load showed 10 s of one picture (session 1411). */
        const val STILL_S = 20
        const val MIN_PRESSES = 3
        const val PRESS_WAIT_S = 5
        const val TOP_LINES = 4
        const val LOOP_SHARE = 0.9

        /** NativeBridge.freezeProbe's numbers as a [Sample] (its order is in NativeBridge). */
        fun sample(v: LongArray, n: Int): Sample {
            fun at(i: Int) = if (i < n) v[i] else 0L
            val lines = HashMap<Long, Long>()
            val count = at(10).toInt().coerceIn(0, (n - 11) / 2)
            for (i in 0 until count) lines[at(11 + 2 * i)] = at(12 + 2 * i)
            return Sample(at(0), at(1), at(2), at(3), at(4), at(5), at(6), lines, at(9), at(7), at(8))
        }
    }
}
