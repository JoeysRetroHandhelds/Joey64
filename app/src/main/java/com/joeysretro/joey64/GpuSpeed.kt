package com.joeysretro.joey64

/**
 * Auto looks for a faster driver (drvspeed mockup 2026-11-15, scratchpad build_drvspeed.py;
 * ). Works on [GpuTrial]'s chain
 * levels once the trial has a good one, per install and system GPU like the trial:
 *  - a game that ran below full speed, or with its frames' work over 90% of the frame, for [PLAY_MS] of play on the
 *    driver in use gets the next untried level of the chain on its next start ([judge] gives [Verdict.Next]; [start]
 *    gives [Start.Run], pop-up 1);
 *  - after [PLAY_MS] of that game on it, the two drivers' mean work a frame on that game is compared: [FASTER] less
 *    keeps it for the device ([Verdict.Kept], pop-up 2a; the caller moves the trial's good level), else back
 *    ([Verdict.Back], 2b). The rest of the chain gets its turn the same way, one game start at a time;
 *  - a tried driver that doesn't load, shows no picture or stops the emulator is failed ([failed], card 3 or, next
 *    start, [Start.Gone]);
 *  - the players' reports' list ([GpuOrder]) can put a driver ahead of the one in use: [start] runs it on any game
 *    (pop-up 4) and [judge] keeps it unless it's [FASTER] slower on a game measured on both.
 * Measurements: the host's work a frame (acquire, emulation, present: not the speed cap's or audio's waits), taken
 * only over stretches of normal play ([measure]).
 */
class GpuSpeed(private val store: GpuTrial.Store, private val install: String, private val systemGpu: String, private val levels: Int, private val asked: Int = 1) {
    private val key = "speed|$install|$systemGpu"
    private val mPrefix = "spdm|$install|$systemGpu|"
    /** When the try last [begin]s (ms, [clock]), and the level whose last low-memory end wasn't counted. */
    private val beganKey = "spdat|$install|$systemGpu"
    private val memKey = "spdmem|$install|$systemGpu"
    /** The process the try began in ([GpuTrial.decide]'s rule: only its own low-memory end lets it off). */
    private val pidKey = "spdpid|$install|$systemGpu"
    var clock: () -> Long = { System.currentTimeMillis() }
    var pid: () -> Int = { 0 }
    /** Measures are kept per resolution ([drawn], 1 = native): a game at 2x and at 4x isn't one game (review 2026-11-15). */
    private var drawn = asked
    private val mSuffix get() = if (drawn > 1) "@$drawn" else ""

    /** The start's resolution is [res] (ResStep.packed) after all: the driver in use can't draw the one [asked] for. Its play is kept, and judged, under that one. */
    fun drawnAt(res: Int) { drawn = res }

    /** The start's first picture was drawn at [step]: [drawnAt] and [meter] go by it, also when the one expected didn't fit the GPU's memory. */
    fun startedAt(step: com.joeysretro.joey64.video.ResStep, meter: Meter) {
        drawnAt(step.packed)
        meter.startedAt(step.option)
    }

    /**
     * A try of [level] on [md5] ([ANY]: any game, from the reports' list); [begun] from the game's load until the session
     * ends cleanly ([ended]), so a start that finds it still set knows the last one died, before or after a picture
     * (review 2026-11-15: one that died after drawing was run again at every start); [drew] once a picture showed.
     * [asked] and [drawn]: the resolution asked for and the one the good level drew when the try was planned (0 from the list).
     */
    data class Try(val md5: String, val level: Int, val fromList: Boolean, val begun: Boolean = false, val drew: Boolean = false,
                   val asked: Int = 0, val drawn: Int = 0)

    /** One game on one level: the frames' work (ms), how many, the play (ms) and the emulated frames in it. */
    data class Measure(val workMs: Double, val frames: Long, val playMs: Long, val runFrames: Long) {
        val mean get() = if (frames > 0) workMs / frames else 0.0
        fun speed(fps: Double) = if (playMs > 0 && fps > 0) runFrames / (playMs / 1000.0) / fps else 0.0
        operator fun plus(o: Measure) = Measure(workMs + o.workMs, frames + o.frames, playMs + o.playMs, runFrames + o.runFrames)
    }

    /**
     * The play's stretches, from running totals sampled every second. Only play at [start], the resolution the game
     * started at, counts: the measures are kept under that one, and it can change during the play (the Upscale hotkeys).
     */
    class Meter(private var start: String?) {
        private var last: Measure? = null
        private var sum = Measure(0.0, 0, 0, 0)

        /** [total]: the totals now (play: the clock); [normal]: normal play; [res]: the resolution the game is drawn at, null while a new one waits. */
        fun sample(total: Measure, normal: Boolean, res: String?) {
            val ok = normal && res == start
            val l = last
            if (ok && l != null && total.frames >= l.frames) sum += Measure(total.workMs - l.workMs, total.frames - l.frames,
                total.playMs - l.playMs, (total.runFrames - l.runFrames).coerceAtLeast(0))
            last = if (ok) total else null
        }

        /** The stretch under way ends here, uncounted since the last sample (a resolution changed, the game left the screen). */
        fun cut() { last = null }

        /** The start is drawn at [option], not at the one expected: what counts from here. */
        fun startedAt(option: String) { if (option != start) { start = option; last = null; sum = Measure(0.0, 0, 0, 0) } }

        /** What was counted since the last take. */
        fun take(): Measure = sum.also { sum = Measure(0.0, 0, 0, 0) }
    }

    /**
     * [note]: a level whose try failed since the last start, for [Start.Gone]. [uneven]: the levels that can't be compared with
     * a good one at a resolution asked for ([pair]), as the two draw it at different ones.
     */
    private data class State(val now: Try?, val tried: Map<Int, String>, val note: Int? = null, val uneven: Set<String> = emptySet())
    private fun pair(level: Int, good: Int) = "$level-$good@$asked"

    private fun read(): State {
        var now: Try? = null; val tried = LinkedHashMap<Int, String>(); var note: Int? = null; var uneven = emptySet<String>()
        for (part in store.get(key).orEmpty().split(';')) {
            val name = part.substringBefore('='); val v = part.substringAfter('=', "")
            when (name) {
                "try" -> v.split(':').takeIf { it.size == 7 }?.let { p ->
                    p[1].toIntOrNull()?.let { now = Try(p[0], it, p[2] == "1", p[3] == "1", p[4] == "1", p[5].toIntOrNull() ?: 0, p[6].toIntOrNull() ?: 0) } }
                "tried" -> for (e in v.split(',')) e.split(':').takeIf { it.size == 2 }?.let { p -> p[0].toIntOrNull()?.let { tried[it] = p[1] } }
                "note" -> note = v.toIntOrNull()
                "uneven" -> uneven = v.split(',').filter { it.isNotEmpty() }.toSet()
            }
        }
        return State(now, tried, note, uneven)
    }

    private fun write(s: State) {
        val parts = mutableListOf<String>()
        s.now?.let { parts += "try=${it.md5}:${it.level}:${b(it.fromList)}:${b(it.begun)}:${b(it.drew)}:${it.asked}:${it.drawn}" }
        if (s.tried.isNotEmpty()) parts += "tried=" + s.tried.entries.joinToString(",") { "${it.key}:${it.value}" }
        s.note?.let { parts += "note=$it" }
        if (s.uneven.isNotEmpty()) parts += "uneven=" + s.uneven.joinToString(",")
        store.put(key, parts.joinToString(";").ifEmpty { null })
    }

    private fun b(v: Boolean) = if (v) "1" else "0"

    /** What each tried level did: [FASTER_KEPT], [SLOWER] or [FAILED]. */
    fun tried(): Map<Int, String> = read().tried

    /** The try under way, if any. */
    fun current(): Try? = read().now

    sealed interface Start {
        /** This start runs [t]'s level. */
        data class Run(val t: Try) : Start
        /** [level]'s try failed since the last start (it didn't load, or the emulator stopped): back on the good level. */
        data class Gone(val level: Int, val why: String) : Start
        data object None : Start
    }

    /**
     * At a start of [md5] with the trial's good level [good]: a try for this game (or any game) runs; a try that began
     * and never drew died ([GpuTrial.STOPPED]); [listLevel] (the reports' list's pick, ahead of [good]) starts a try.
     * [skip]: levels the trial already failed here, never tried, a waiting one neither. [inRoom]: a netplay room runs the
     * good level, and a waiting try stays for the next play outside one.
     */
    fun start(md5: String?, good: Int, listLevel: Int?, memoryKillAt: Long? = null, killedPid: Int? = null,
              skip: Set<Int> = emptySet(), inRoom: Boolean = false): Start {
        if (inRoom) return Start.None
        // Earlier installs' and system drivers' records never apply again (the key changed): drop them. The same GPU's
        // other key stays, as in GpuTrial.decide.
        for (k in store.keys()) if (k.substringBefore('|') in RECORDS && !GpuTrial.sameRecords(k, install, systemGpu)) store.put(k, null)
        var s = read()
        s.now?.let { t ->
            if (t.level == good || t.level >= levels || t.level in skip) { s = s.copy(now = null); write(s) }
            // Ended for low memory after the try began (GpuTrial.decide): not counted once; it starts over. A second in a
            // row at the same level counts.
            else if (t.begun && memoryKillAt != null && (store.get(beganKey)?.toLongOrNull() ?: Long.MAX_VALUE) <= memoryKillAt &&
                (killedPid == null || store.get(pidKey)?.toIntOrNull()?.let { it == killedPid } != false) &&
                store.get(memKey) != t.level.toString()) {
                store.put(memKey, t.level.toString())
                s = s.copy(now = t.copy(begun = false, drew = false)); write(s)
            }
            else if (t.begun) {
                store.put(memKey, null)
                write(s.copy(now = null, tried = s.tried + (t.level to FAILED), note = null))
                return Start.Gone(t.level, GpuTrial.STOPPED)
            }
        }
        s.note?.let { n -> write(s.copy(note = null)); return Start.Gone(n, "") }
        val t = s.now
        if (t != null && (t.md5 == ANY || t.md5 == md5)) return Start.Run(t)
        if (t == null && listLevel != null && listLevel != good && listLevel in 0 until levels && listLevel !in s.tried && listLevel !in skip) {
            val n = Try(ANY, listLevel, true)
            write(s.copy(now = n))
            return Start.Run(n)
        }
        return Start.None
    }

    /** Just before the game loads with the try's level: it counts as stopped until the session [ended]. */
    fun begin() { val s = read(); s.now?.let { store.put(beganKey, clock().toString()); store.put(pidKey, pid().toString()); write(s.copy(now = it.copy(begun = true, drew = false))) } }

    /** The session ended cleanly (the game screen stopped): the next start isn't a died one. */
    fun ended() { val s = read(); s.now?.let { if (it.begun) write(s.copy(now = it.copy(begun = false))) } }

    /** The game screen is back after [ended] (from the background) with a picture shown: running again. */
    fun again() { val s = read(); s.now?.let { if (it.drew && !it.begun) write(s.copy(now = it.copy(begun = true))) } }

    /** The game didn't load (not the driver's doing): the start doesn't count. */
    fun cancel() { val s = read(); s.now?.let { write(s.copy(now = it.copy(begun = false))) } }

    /** The try's driver showed a picture. */
    fun drew() { val s = read(); store.put(memKey, null); s.now?.let { if (!it.drew) write(s.copy(now = it.copy(drew = true))) } }

    /** The try's [level] can't work here; the next start is back on the good level. [note]: say so at that start (no card was shown). */
    fun failed(level: Int, note: Boolean) {
        val s = read()
        write(s.copy(now = if (s.now?.level == level) null else s.now, tried = s.tried + (level to FAILED), note = if (note) level else s.note))
    }

    private fun measures(md5: String): Map<Int, Measure> = parse(store.get(mPrefix + md5 + mSuffix))

    private fun parse(v: String?): Map<Int, Measure> = v.orEmpty().split(',').mapNotNull { e ->
        val p = e.split(':'); if (p.size != 5) return@mapNotNull null
        val l = p[0].toIntOrNull() ?: return@mapNotNull null
        l to Measure(p[1].toDoubleOrNull() ?: return@mapNotNull null, p[2].toLongOrNull() ?: 0, p[3].toLongOrNull() ?: 0, p[4].toLongOrNull() ?: 0)
    }.toMap()

    fun measure(md5: String, level: Int): Measure? = measures(md5)[level]

    /** Adds a stretch of normal play of [md5] on [level]. */
    fun measure(md5: String, level: Int, m: Measure) {
        if (m.frames <= 0 || m.playMs <= 0) return
        val all = measures(md5).toMutableMap()
        all[level] = (all[level] ?: Measure(0.0, 0, 0, 0)) + m
        store.put(mPrefix + md5 + mSuffix, all.entries.joinToString(",") { (l, v) -> "$l:${"%.1f".format(java.util.Locale.ROOT, v.workMs)}:${v.frames}:${v.playMs}:${v.runFrames}" })
    }

    sealed interface Verdict {
        data object None : Verdict
        /** The game is slow on the good level: [level] is tried at its next start. */
        data class Next(val level: Int) : Verdict
        /** [level] was faster than [from]: it's the good level now (the caller moves the trial). */
        data class Kept(val level: Int, val from: Int, val fromList: Boolean) : Verdict
        /** [level] wasn't faster, or couldn't be [compared] with [to] at one resolution: the next start is back on [to]. */
        data class Back(val level: Int, val to: Int, val compared: Boolean = true) : Verdict
    }

    /**
     * After a stretch of [md5] on [level] (the good level [good], or the try's), at [fps] (the game's frame rate):
     * what happens next. [skip]: levels the trial already failed, never tried.
     */
    fun judge(md5: String, level: Int, good: Int, fps: Double, skip: Set<Int>): Verdict {
        val s = read()
        val m = measures(md5)
        val t = s.now
        if (t != null && t.level == level && level != good) {
            val mt = m[level] ?: return Verdict.None
            if (mt.playMs < PLAY_MS) return Verdict.None
            val mc = m[good]?.takeIf { it.playMs >= COMPARE_MS && it.frames > 0 }
            // The two drivers draw what was asked for at different resolutions (one has less memory): nothing is said about the
            // level but for that resolution. Resolution changed since the good one was measured: nothing at all.
            val uneven = t.asked == asked && t.drawn != drawn
            if (!t.fromList && (uneven || mc == null)) {
                write(s.copy(now = null, uneven = if (t.asked == asked) s.uneven + pair(level, good) else s.uneven))
                return Verdict.Back(level, good, compared = false)
            }
            val keep = when {
                mc == null -> t.fromList     // the reports' pick with nothing here to compare it to: it worked, keep it
                t.fromList -> mt.mean <= mc.mean / FASTER
                else -> mt.mean <= mc.mean * FASTER || (mc.speed(fps) < SLOW && mt.speed(fps) >= mc.speed(fps) + 0.03)
            }
            return if (keep) {
                write(s.copy(now = null, tried = s.tried + (level to FASTER_KEPT) + (good to SLOWER), note = null))
                Verdict.Kept(level, good, t.fromList)
            } else {
                write(s.copy(now = null, tried = s.tried + (level to SLOWER)))
                Verdict.Back(level, good)
            }
        }
        if (t == null && level == good) {
            val mc = m[good] ?: return Verdict.None
            if (mc.playMs < PLAY_MS) return Verdict.None
            val budget = if (fps > 0) 1000.0 / fps else 16.7
            if (mc.speed(fps) >= SLOW && mc.mean <= budget * BUSY) return Verdict.None
            val next = (0 until levels).firstOrNull { it != good && it !in s.tried && it !in skip && pair(it, good) !in s.uneven } ?: return Verdict.None
            write(s.copy(now = Try(md5, next, false, asked = asked, drawn = drawn)))
            return Verdict.Next(next)
        }
        return Verdict.None
    }

    /**
     * Each level measured here at this resolution, its mean work a frame over every game (ms), or null for a failed one; for
     * Settings. The resolution's '@' is looked for after [mPrefix]: the GPU's own key can hold one ("Mali-G615 MC2@system").
     */
    fun summary(): Map<Int, Double?> {
        val sum = HashMap<Int, Measure>()
        for (k in store.keys()) if (k.startsWith(mPrefix) && (if (mSuffix.isEmpty()) k.indexOf('@', mPrefix.length) < 0 else k.endsWith(mSuffix)))
            for ((l, v) in parse(store.get(k))) sum[l] = (sum[l] ?: Measure(0.0, 0, 0, 0)) + v
        val out = LinkedHashMap<Int, Double?>()
        for ((l, v) in sum) if (v.frames > 0) out[l] = v.mean
        for ((l, why) in read().tried) if (why == FAILED) out[l] = null
        return out
    }

    companion object {
        const val ANY = "*"
        /** The `device` pref "speed_note": [note] with the [install] it was measured on, as this class's keys have it. */
        fun savedNote(install: String, note: String) = "$install|$note"
        /** The note in [saved] when it's from this [install], else empty: an update brings new drivers, so the old numbers go. */
        fun noteOf(saved: String?, install: String): String = saved?.takeIf { it.startsWith("$install|") }?.substring(install.length + 1).orEmpty()
        /** What this class's store keys start with (GpuTrial.sameRecords). */
        private val RECORDS = setOf("speed", "spdat", "spdmem", "spdpid", "spdm")
        /** Play on one game before it's judged (the mockup: 3 minutes). */
        const val PLAY_MS = 180_000L
        /** The driver in use needs this much of the same game to be compared with. */
        const val COMPARE_MS = 60_000L
        /** Kept when its work a frame is at most this share of the other's (5% faster). */
        const val FASTER = 0.95
        /** Below this share of full speed, or with work over [BUSY] of the frame, a game is slow. */
        const val SLOW = 0.97
        const val BUSY = 0.9
        const val FASTER_KEPT = "faster"
        const val SLOWER = "slower"
        const val FAILED = "failed"
    }
}
