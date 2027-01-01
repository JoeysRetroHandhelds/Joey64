package com.joeysretro.joey64.reports

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/*
 * Reports (2026-11-08: reports mockup, version A, asked once over the library): when the
 * user turns Send reports on, Joey64 sends at most once a day how games ran on this device, games with
 * no cover or a cover the user replaced, and crashes, to the report server (server/reports, a Cloudflare
 * Worker). Off sends nothing and keeps nothing: sessions aren't even recorded. Testing builds start On
 * (ReportPrefs.onByDefault).
 *
 * Files, all under files/reports/:
 *  - pending/<time>-<pid>.json: a finished play session waiting to be sent (an event, plus the gpu and
 *    driver it ran on, which go in the report's device part).
 *  - open/<pid>-<eventId>.json: the session being played, rewritten every few seconds. One left behind by a process
 *    that is gone is a session that didn't end with a quit (ReportSender turns it into an event).
 *  - covers-sent.txt: the cover events already sent ("md5 kind cover"), so each is sent once.
 */

/** Send reports and what goes with it, in its own prefs file. */
object ReportPrefs {
    private fun p(ctx: Context) = ctx.getSharedPreferences("reports", Context.MODE_PRIVATE)

    /**
     * Testing builds (a fourth version number, Releases.isTesting) start with Send reports on and don't ask
     * (2026-11-11); Settings › About still turns it off.
     * Public builds start Off. Only a choice the user made is stored, so a public build installed over a testing
     * one is Off and asks again, unless they set it themselves.
     */
    internal fun onByDefault(version: String) = com.joeysretro.joey64.launcher.update.Releases.isTesting(version)
    private val testing: Boolean get() = onByDefault(com.joeysretro.joey64.BuildConfig.VERSION_NAME)

    fun on(ctx: Context) = p(ctx).getBoolean("on", testing)

    /**
     * The RetroAchievements names this device has signed in with (user and display name), masked in every log a report
     * sends (release audit 0.2.8: whole logs carried rcheevos' and older builds' "signing in as" lines). Kept after a
     * sign-out, so logs written before it are still cleaned; local only, like the sign-in itself.
     */
    fun maskNames(ctx: Context): List<String> = p(ctx).getStringSet("mask_names", null)?.toList().orEmpty()
    fun addMaskNames(ctx: Context, names: List<String>) {
        val add = names.map { it.trim() }.filter { it.length >= 2 }
        val old = p(ctx).getStringSet("mask_names", null).orEmpty()
        if (old.containsAll(add)) return
        p(ctx).edit().putStringSet("mask_names", (old + add).toSet()).apply()
    }

    /**
     * One report with Send reports off (the driver trial's end card, "Send what happened, then start"; gputry
     * mockup 2026-11-15, screen 3c): the game screen records that play and the library sends it once, sessions only.
     */
    private val processToken by lazy { UUID.randomUUID().toString() }
    fun once(ctx: Context) = p(ctx).getBoolean("once", false)
    fun setOnce(ctx: Context, once: Boolean) {
        p(ctx).edit().putBoolean("once", once).remove("once_pid").putString("once_token", if (once) processToken else null).apply()
        if (once) install(ctx)
    }

    /**
     * The game screen records its session: Send reports on, or a one-off asked for in this process (this play only:
     * review 2026-11-15, the one-off stayed on until a send went and every play meanwhile was recorded).
     */
    fun recording(ctx: Context) = on(ctx) || (once(ctx) && p(ctx).getString("once_token", null) == processToken)

    /** The library's question was answered (or Send reports set in Settings): it is never asked again. */
    fun asked(ctx: Context) = p(ctx).getBoolean("asked", testing)
    fun setAsked(ctx: Context) = p(ctx).edit().putBoolean("asked", true).apply()

    private const val FIRST_LAUNCH = "first_unanswered_launch"

    // Begin at this version's first launch, never install time on an upgrade from an older public build.
    fun firstLaunch(ctx: Context) {
        val root = ReportFiles.dir(ctx)
        CrashPosts.trim(File(root, "refused"))
        if (!asked(ctx)) CrashPosts.trim(File(root, "java"))
        if (!asked(ctx) && !p(ctx).contains(FIRST_LAUNCH))
            p(ctx).edit().putLong(FIRST_LAUNCH, System.currentTimeMillis()).commit()
    }

    internal fun consentFloor(answered: Boolean, first: Long, now: Long) =
        if (!answered && first in 1..now) first else now

    /** A first Yes includes startup crashes. Re-enabling after Off always starts a new window. */
    fun setOn(ctx: Context, on: Boolean) {
        val e = p(ctx).edit().putBoolean("on", on).putBoolean("asked", true).remove(FIRST_LAUNCH)
        if (on && !ReportPrefs.on(ctx)) e.remove("once_token").remove("once").putLong("exits_after",
            consentFloor(asked(ctx), p(ctx).getLong(FIRST_LAUNCH, 0), System.currentTimeMillis()))
        e.apply()
        if (on) install(ctx) else { setOnce(ctx, false); ReportFiles.clear(ctx) }
    }

    /** The random report ID (a UUID v4), made the first time it's needed. */
    fun install(ctx: Context): String = p(ctx).getString("install", null) ?: newId(ctx)

    /**
     * The Report ID as Settings shows it (reportid mockup 2026-12-07): the UUID's first 8 hex characters, enough
     * to find a player's reports when they ask for them to be deleted (the privacy policy; server README).
     */
    fun shownId(ctx: Context): String = install(ctx).take(8)

    /** Make a new ID: a new random ID; reports from before can no longer be linked to the next ones. */
    fun newId(ctx: Context): String = UUID.randomUUID().toString().also { p(ctx).edit().putString("install", it).apply() }

    /** The UTC day (yyyy-mm-dd) of the last report the server took. */
    fun lastSentDay(ctx: Context): String? = p(ctx).getString("sent_day", null)
    internal fun reserveCrashPost(ctx: Context): Boolean {
        val prefs = p(ctx)
        return CrashPosts.reserve(ReportSender.today(), prefs.getString("crash_day", null), prefs.getInt("crash_posts", 0)) { day, count ->
            prefs.edit().putString("crash_day", day).putInt("crash_posts", count).commit()
        }
    }
    fun setLastSentDay(ctx: Context, day: String) = p(ctx).edit().putString("sent_day", day).putLong("sent_at", System.currentTimeMillis()).apply()
    /** When the last report the server took went (ms), for Send now's line; 0 before the first. */
    fun lastSentAt(ctx: Context): Long = p(ctx).getLong("sent_at", 0L)

    /**
     * Send now's line when only the day of the last report is known (a report sent by a build before sent_at was
     * kept; 2026-11-12, F4): "today", "yesterday", "Nov 11", "Nov 11, 2025", by UTC day as the day is kept.
     * Null for no day or one that doesn't read.
     */
    fun sentDayLabel(day: String?, today: java.time.LocalDate = java.time.LocalDate.now(java.time.ZoneOffset.UTC)): String? {
        val d = try { java.time.LocalDate.parse(day ?: return null) } catch (e: java.time.format.DateTimeParseException) { return null }
        return when {
            d == today -> "today"
            d == today.minusDays(1) -> "yesterday"
            d.year == today.year -> java.time.format.DateTimeFormatter.ofPattern("MMM d", java.util.Locale.US).format(d)
            else -> java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy", java.util.Locale.US).format(d)
        }
    }

    /** Process exits recorded before this time (ms) are not reported. On by default (a testing build): since it was installed. */
    fun exitsAfter(ctx: Context): Long = p(ctx).getLong("exits_after", if (testing) installedAt(ctx) else Long.MAX_VALUE)
    private fun installedAt(ctx: Context): Long =
        try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).firstInstallTime } catch (e: Exception) { System.currentTimeMillis() }
    fun setExitsAfter(ctx: Context, t: Long) = p(ctx).edit().putLong("exits_after", t).commit()
}

object ReportFiles {
    fun dir(ctx: Context) = File(ctx.filesDir, "reports")
    fun pending(ctx: Context) = File(dir(ctx), "pending").apply { mkdirs() }
    fun open(ctx: Context) = File(dir(ctx), "open").apply { mkdirs() }
    fun coversSent(ctx: Context) = File(dir(ctx), "covers-sent.txt")

    /** Send reports Off: nothing waiting is kept. covers-sent.txt goes too, so turning it on again starts fresh. */
    fun clear(ctx: Context) {
        // Serialize clearing with library scan writes and acknowledgements.
        synchronized(LibraryRecords) { dir(ctx).deleteRecursively() }
    }

    /** Writes [text] to [f] whole or not at all. */
    fun write(f: File, text: String) {
        f.parentFile?.mkdirs()
        val part = File(f.parentFile, f.name + ".part")
        part.writeText(text)
        if (!part.renameTo(f)) { part.delete(); throw java.io.IOException("Report commit failed") }
    }
}

/**
 * One play session, kept by the game screen while Send reports is on: the time played at normal
 * speed and the frames run and drawn in it (paused, the pause menu and fast-forward don't count), and
 * the host's numbers for the whole run ([native], NativeBridge.sessionStats). [base] has the session's
 * fixed fields (md5, renderer, scale, settings, refreshHz, fromState, cheats) and gpu / driver.
 */
class SessionTracker(private val openFile: File, private val pendingDir: File, private val base: JSONObject,
                     private val allowed: () -> Boolean = { true }) {
    private val evidence = JSONObject()
    private val history = ArrayDeque<JSONObject>()
    private var trim = -1
    init {
        if (!base.has("eventId")) base.put("eventId", UUID.randomUUID().toString().replace("-", ""))
        if (!base.has("startedAt")) base.put("startedAt", System.currentTimeMillis())
    }

    @Synchronized fun merge(fields: JSONObject) {
        for (key in fields.keys()) base.put(key, fields.get(key))
    }

    @Synchronized fun note(key: String, value: Any?) { evidence.put(key, value) }
    @Synchronized fun pressure(level: Int) { trim = level }
    @Synchronized fun action(name: String) {
        if (done || evidence.optString("action") == name) return
        note("action", name)
        writeOpen()
    }

    @Synchronized fun planned(kind: String, reason: String) {
        note("restart", kind)
        note("reason", reason)
        note("action", "restart")
    }

    /** One sample per existing five-second tick. No frame callback or additional file write. */
    @Synchronized fun sample(frameMs: Double, rssMb: Long) {
        if (allDrawn > 0 && bgSince == 0L && evidence.optString("lifecycle") == "foreground" &&
            evidence.optString("action") in listOf("startup", "resume", "core")) note("action", "render")
        val row = JSONObject()
        fun add(key: String, n: Double?) {
            if (n != null && n in 0.0..1e9) row.put(key, Math.round(n * 100) / 100.0)
        }
        add("seconds", seconds.toDouble())
        add("frameMs", frameMs)
        add("frames", allDrawn.toDouble())
        add("rssMb", rssMb.toDouble())
        add("gpuMs", stats?.getOrNull(13))
        add("underruns", stats?.getOrNull(0))
        add("p95Ms", stats?.getOrNull(10))
        add("trim", trim.toDouble())
        if (history.size == 6) history.removeFirst()
        history.addLast(row)
    }

    private var ms = 0L
    private var run = 0L
    private var drawn = 0L
    private var lastAt = -1L
    private var lastRun = 0
    private var lastDrawn = 0
    private var allDrawn = 0L
    private var stats: DoubleArray? = null
    private val play = SteadyPlay()
    @Synchronized fun interruptPlay() = play.interrupt()
    @Synchronized fun samplePlay(now: Long, frames: Int, underruns: Double, target: Double,
                                 hitchMs: Double = 0.0, compiling: Long = -1L) =
        play.sample(now, frames, underruns, target, hitchMs, compiling)

    /**
     * "Pick where to start" is up: no game runs yet. The wait is no play time, nothing is left for the next start to send
     * if the process ends in it, and a game screen closed from there sends nothing ([finish]): it went as a play of 178 s
     * with no frame drawn, a game that didn't boot. Off once a start is picked: the play counts from there.
     */
    private var choosing = false
    @Synchronized fun choosing(on: Boolean, now: Long) {
        if (done || choosing == on) return
        choosing = on
        if (on) openFile.delete()
        else { if (lastAt >= 0) lastAt = now; writeOpen() }
    }

    /**
     * Every few seconds, and when play stops or starts: the time since the last call counts when
     * [counting] (playing at normal speed through all of it, as far as the caller knows).
     */
    @Synchronized fun tick(counting: Boolean, framesRun: Int, framesDrawn: Int, now: Long) {
        if (lastAt >= 0 && counting && !choosing && now > lastAt) {
            ms += now - lastAt
            run += (framesRun - lastRun).coerceAtLeast(0)
            drawn += (framesDrawn - lastDrawn).coerceAtLeast(0)
        }
        if (lastAt >= 0) allDrawn += (framesDrawn - lastDrawn).coerceAtLeast(0) else allDrawn = framesDrawn.toLong().coerceAtLeast(0)
        lastAt = now; lastRun = framesRun; lastDrawn = framesDrawn
    }

    val seconds get() = ms / 1000

    /** The host's numbers so far (NativeBridge.sessionStats), taken with each tick. */
    @Synchronized fun native(v: DoubleArray, n: Int) { stats = v.copyOf(n) }

    /** Settings learned while playing (interpolation's), beside the ones the play started with. */
    @Synchronized fun settings(more: Map<String, Any>) {
        val o = base.optJSONObject("settings") ?: JSONObject().also { base.put("settings", it) }
        for ((k, v) in more) o.put(k, v)
    }

    /** A fixed field that can change while playing (cheats turned on in the pause menu). */
    @Synchronized fun put(key: String, value: Any) { base.put(key, value) }

    /**
     * When the game screen went to the background (wall clock ms), 0 while in front: a process Android ends there
     * ([ReportSender] sweepOpen) is sent with how long it had been in the background (bgSeconds), not as a problem in
     * play (reports 909 and 1102, 2026-12-05: a Thor in the background two hours before the kill).
     */
    private var bgSince = 0L
    @Synchronized fun background(now: Long) { bgSince = now; note("lifecycle", "background") }
    @Synchronized fun foreground() { bgSince = 0L; note("lifecycle", "foreground") }

    /*
     * How the play stands now, for an end nobody saw (crash capture audit 2026-12-09, gaps 1, 5 and 6): written into the
     * open file with every [writeOpen], so a process swiped away or killed while the core was stuck in a frame, the game
     * frozen or the GPU lost is still sent as stuck, frozen or gpu ([ReportSender] sweep, [sweptEnded]). And the
     * session's freeze numbers: the longest still stretch (FreezeCheck), the longest frozen one, the longest the core was
     * seen in one frame.
     */
    private var stuckMs = 0L
    private var stuckMaxMs = 0L
    private var frozenNow = false
    private var gpuLost = false
    private var stillMaxMs = 0L
    private var frozenMaxMs = 0L
    @Synchronized fun live(stuckMs: Long, frozenNow: Boolean, stillMaxMs: Long, frozenMaxMs: Long) {
        this.stuckMs = stuckMs.coerceAtLeast(0)
        stuckMaxMs = maxOf(stuckMaxMs, this.stuckMs)
        this.frozenNow = frozenNow
        this.stillMaxMs = maxOf(this.stillMaxMs, stillMaxMs)
        this.frozenMaxMs = maxOf(this.frozenMaxMs, frozenMaxMs)
    }
    @Synchronized fun gpuLost() { gpuLost = true }

    /** The session as sent, ended by "quit" or "crash"; the gpu and driver stay in it for the sender. */
    @Synchronized fun event(ended: String): JSONObject = JSONObject(base.toString()).apply {
        put("type", "session")
        put("seconds", seconds)
        if (play.sustained) put("steadyPlayIssue", true)
        if (play.lowAverage) put("lowAverage", true)
        if (play.startupIssue) put("startupPlayIssue", true)
        if (play.startupIssue || play.sustained) put("playPhases", play.summary())
        if (ms >= 1000) {
            put("emuFps", round1(run * 1000.0 / ms))
            put("drawnFps", round1(drawn * 1000.0 / ms))
            put("dupes", round1((run - drawn).coerceAtLeast(0) * 1000.0 / ms))
        }
        put("frames", allDrawn)
        stats?.let { putNative(this, it) }
        // Only the monitor excludes startup. Keep this local decision before merging the live probe.
        if (optLong("hangMaxMs", 0) >= 1000) put("playHang", true)
        // The longest hang: the monitor's, or longer when the core was seen stuck in one frame (the monitor doesn't count
        // the first 180 frames, where the stuck sessions so far all were).
        if (stuckMaxMs >= HANG_MS) put("hangMaxMs", maxOf(optLong("hangMaxMs", 0), stuckMaxMs))
        if (stuckMaxMs >= HANG_MS && optLong("hangs", 0) == 0L) put("hangs", 1)
        put("stillMaxSeconds", stillMaxMs / 1000)
        if (frozenMaxMs > 0) put("frozenSeconds", frozenMaxMs / 1000)
        put("ended", ended)
        put("diagnostics", JSONObject(evidence.toString()).apply {
            put("background", bgSince > 0)
            if (history.isNotEmpty()) put("history", org.json.JSONArray(history.toList()))
            if (ended != "crash") put("exit", if (ended == "next" && has("restart")) "planned" else ended)
        })
        if (bgSince > 0) put("bgSince", bgSince)
    }

    private var done = false

    /** The session so far, for when the process ends without [finish]. Any thread; nothing once finished. */
    @Synchronized fun writeOpen() { if (!done && !choosing && allowed()) try {
        val o = event("crash").put("observedAt", System.currentTimeMillis())
        if (stuckMs > 0) o.put(OPEN_STUCK_MS, stuckMs)
        if (frozenNow) o.put(OPEN_FROZEN, true)
        if (gpuLost) o.put(OPEN_GPU_LOST, true)
        ReportFiles.write(openFile, o.toString())
    } catch (_: java.io.IOException) { /* Retry at the next mark, leaving the previous snapshot intact. */ } }

    /**
     * The game screen closed: the session waits in pending/ for the next send, if [keep] says it's worth sending. [ended]:
     * "quit", "next" (Joey64 restarts the process for another game or for settings) or "stuck" (the core hung in a frame).
     */
    @Synchronized fun finish(ended: String = "quit") {
        if (done) return
        done = true
        if (allowed() && !choosing && (keep(seconds, allDrawn) || evidence.has("restart") || evidence.has("reason") || ended == "stuck")) {
            val snapshot = event(ended)
            try {
                ReportFiles.write(File(pendingDir, "${System.currentTimeMillis()}-${openFile.nameWithoutExtension}.json"), snapshot.toString())
            } catch (_: java.io.IOException) {
                try { ReportFiles.write(openFile, snapshot.put("finished", true).toString()) } catch (_: java.io.IOException) {}
                return
            }
        }
        openFile.delete()
    }

    companion object {
        /** Less than this is a game started to check something: not worth a session. */
        const val MIN_SECONDS = 20L
        /** A game that ran this long and drew fewer than [BOOT_FRAMES] frames didn't boot: kept, it's what we most need to see. */
        const val BOOT_SECONDS = 5L
        const val BOOT_FRAMES = 60L

        fun keep(seconds: Long, frames: Long) = seconds >= MIN_SECONDS || (seconds >= BOOT_SECONDS && frames < BOOT_FRAMES)

        /** A frame open this long is a hang (hitch_monitor's 500 ms). */
        const val HANG_MS = 500L
        /** The core in one frame longer than this is stuck (MainActivity's STUCK_MS): no quit save, ended "stuck". */
        const val STUCK_MS = 2000L
        /** The open file's live fields ([live]): the sweep reads them and takes them out. */
        const val OPEN_STUCK_MS = "stuckMs"
        const val OPEN_FROZEN = "frozenNow"
        const val OPEN_GPU_LOST = "gpuLost"

        /** NativeBridge.sessionStats' order; -1 (or a missing value) means not known, left out. */
        fun putNative(o: JSONObject, v: DoubleArray) {
            fun at(i: Int) = v.getOrNull(i)?.takeIf { it >= 0 && !it.isNaN() }
            at(0)?.let { o.put("underruns", it.toLong()) }
            at(1)?.let { o.put("lagMs", round1(it)) }
            at(2)?.let { o.put("lagMaxMs", round1(it)) }
            at(3)?.let { o.put("thermalMax", it.toInt()) }
            at(4)?.let { o.put("headroomMax", Math.round(it * 100) / 100.0) }
            at(5)?.let { o.put("thermalDrops", it.toInt()) }
            at(6)?.let { o.put("rdpSync", it >= 1) }
            at(7)?.let { o.put("cpuCore", if (it >= 1) "interpreter" else "dynarec") }
            at(8)?.let { o.put("firstFrameMs", it.toLong()) }
            // Added 2026-12-09 (server migrations/0018-session-freezes.sql): hangs and the longest.
            at(16)?.let { o.put("hangs", it.toLong()) }
            at(17)?.takeIf { it > 0 }?.let { o.put("hangMaxMs", it.toLong()) }
            SoundReport.of(v)?.let { o.put("sound", it) }
            val timed = at(9) ?: 0.0
            if (timed > 0) {
                at(10)?.let { o.put("p95Ms", it.toInt()) }
                at(11)?.let { o.put("p99Ms", it.toInt()) }
                at(12)?.let { o.put("slowFrames", it.toLong()) }
                o.put("framesTimed", timed.toLong())
            }
        }
        private fun round1(v: Double) = Math.round(v * 10) / 10.0
    }
}

/** The report the server takes (server/reports/src/validate.js, format 1). Pure: unit tested. */
object ReportJson {
    /** [screenW] x [screenH]: the main screen in pixels, long side first; [dpi] its density (dp = px * 160 / dpi).
     *  [board], [hardware]: Build.BOARD and Build.HARDWARE; [gl], [glVersion]: GL_RENDERER and GL_VERSION, only when
     *  there's no Vulkan GPU (the chip on Android 10-11, which has no SoC name). */
    data class Device(val maker: String?, val model: String?, val soc: String?, val gpu: String?, val driver: String?, val android: Int,
                      val screenW: Int? = null, val screenH: Int? = null, val dpi: Int? = null,
                      val board: String? = null, val hardware: String? = null, val gl: String? = null, val glVersion: String? = null,
                      /** [hdr]: only on a screen that takes HDR10. */ val hdr: JSONObject? = null)

    const val MAX_EVENTS = 200
    private val MD5 = Regex("^[0-9a-f]{32}$")
    private val HEADER = Regex("^[A-Za-z0-9 ]{4}$")
    private val CONTROL = Regex("[\\u0000-\\u001f\\u007f]")

    /** A string the server will take: no control characters, at most [max] long. */
    fun clean(s: String?, max: Int): String? = s?.replace(CONTROL, " ")?.trim()?.take(max)?.takeIf { it.isNotEmpty() }

    fun header(s: String?): String? = s?.takeIf { HEADER.matches(it) }

    fun md5(s: String?): String? = s?.lowercase()?.takeIf { MD5.matches(it) }

    fun report(install: String, app: String, core: String?, d: Device, events: List<JSONObject>): JSONObject = JSONObject().apply {
        put("format", 1)
        put("install", install)
        put("app", clean(app, 32) ?: "?")
        clean(core, 64)?.let { put("core", it) }
        put("device", JSONObject().apply {
            clean(d.maker, 64)?.let { put("maker", it) }
            clean(d.model, 64)?.let { put("model", it) }
            clean(d.soc, 64)?.let { put("soc", it) }
            clean(d.gpu, 64)?.let { put("gpu", it) }
            clean(d.driver, 96)?.let { put("driver", it) }
            if (d.android in 21..99) put("android", d.android)
            // Added 2026-11-08 (server migrations/0003-screen.sql); the server takes each on its own.
            d.screenW?.takeIf { it in 100..10000 }?.let { put("screenW", it) }
            d.screenH?.takeIf { it in 100..10000 }?.let { put("screenH", it) }
            d.dpi?.takeIf { it in 60..1000 }?.let { put("dpi", it) }
            // Added 2026-12-09 (server migrations/0016-device-chip.sql).
            clean(d.board, 64)?.takeIf { it != "unknown" }?.let { put("board", it) }
            clean(d.hardware, 64)?.takeIf { it != "unknown" }?.let { put("hardware", it) }
            clean(d.gl, 96)?.let { put("gl", it) }
            clean(d.glVersion, 96)?.let { put("glVersion", it) }
            // Added 2026-12-25 (server migrations/0021-hdr.sql); a server without it leaves it out.
            d.hdr?.let { put("hdr", it) }
        })
        put("events", JSONArray(events))
    }

    /**
     * HDR: what the screen says about itself and, once it was calibrated, the numbers picked for it. [setting]: the
     * brightness setting, which normal white moves with. [on]: All games' HDR.
     */
    fun hdr(s: com.joeysretro.joey64.video.HdrScreen, p: com.joeysretro.joey64.video.HdrPick, on: Boolean, setting: Float): JSONObject = JSONObject().apply {
        fun light(k: String, v: Float) { if (v.isFinite() && v in 0f..100000f) put(k, Math.round(v * 10000.0) / 10000.0) }
        put("on", on)
        light("screenPeak", s.peak); light("screenAverage", s.average); light("screenMin", s.min)
        put("types", JSONArray(s.types.filter { it in 0..99 }.take(8)))
        put("ratio", s.ratio)
        if (p.done) {
            put("peak", com.joeysretro.joey64.video.Hdr.peak(s, p)); put("white", com.joeysretro.joey64.video.Hdr.white(s, p, setting))
            p.gone?.let { put("gone", it) }
            if (p.answer in com.joeysretro.joey64.video.Hdr.ANSWERS) put("answer", p.answer)
        }
        if (p.failed) put("failed", true)
    }

    /** A session event as the server takes it: the sender's own fields (gpu, driver) taken out. */
    fun session(stored: JSONObject, header: String?): JSONObject? {
        val md5 = md5(stored.optString("md5")) ?: return null
        return JSONObject().apply {
            put("type", "session")
            md5(stored.optString("eventId"))?.let { put("eventId", it) }
            stored.optJSONObject("diagnostics")?.let { put("diagnostics", it) }
            stored.optJSONObject("sound")?.let(SoundReport::clean)?.let { put("sound", it) }
            put("md5", md5)
            header(header)?.let { put("header", it) }
            clean(stored.optString("renderer"), 16)?.let { put("renderer", it) }
            // 1.5, 2.5 and 3.5 are half steps; a whole one goes as a whole number.
            stored.optDouble("scale", 0.0).takeIf { it in 1.0..16.0 && it * 2 % 1.0 == 0.0 }?.let { put("scale", if (it % 1.0 == 0.0) it.toInt() else it) }
            stored.optJSONObject("settings")?.let { put("settings", settings(it)) }
            put("seconds", stored.optLong("seconds").coerceIn(0, 7 * 24 * 3600))
            for (k in listOf("emuFps", "drawnFps", "dupes")) if (stored.has(k)) put(k, stored.getDouble(k).coerceIn(0.0, 1000.0))
            // Numbers: name to the largest value the server takes (server/reports/src/validate.js).
            for ((k, max) in NUMBERS) if (stored.has(k)) {
                val v = stored.optDouble(k)
                if (!v.isNaN() && v >= 0) put(k, if (k in WHOLE) v.coerceAtMost(max).toLong() else v.coerceAtMost(max))
            }
            for (k in listOf("rdpSync", "fromState")) if (stored.has(k)) put(k, stored.optBoolean(k))
            stored.optString("cpuCore").takeIf { it == "interpreter" || it == "dynarec" }?.let { put("cpuCore", it) }
            // Added 2026-11-09 (server migrations/0004-gpu-rules.sql): why this driver and renderer ran.
            for (k in listOf("driverRule", "rendererRule")) clean(stored.optString(k), 120)?.let { put(k, it) }
            if (stored.has("trialLevel")) stored.optInt("trialLevel", -1).takeIf { it in 0..2 }?.let { put("trialLevel", it) }
            stored.optString("pickedBy").takeIf { it == "auto" || it == "user" }?.let { put("pickedBy", it) }
            // Added 2026-11-15 (server migrations/0007-driver-speed.sql): the driver that ran, for the drivers' ranking.
            stored.optString("driverId").takeIf { Regex("[a-z0-9]{1,16}").matches(it) }?.let { put("driverId", it) }
            put("ended", stored.optString("ended").takeIf { it in ENDED } ?: "quit")
            // Added 2026-11-14 (server migrations/0006-netplay-log.sql): the room's figures and the log excerpt.
            stored.optJSONObject("netplay")?.let { n -> netplay(n)?.let { put("netplay", it) } }
            // An end Android described but no reason covers is said even when the session has no excerpt (one in the background).
            val exitDetail = if (stored.optString("ended") == "gone") stored.optString("exitDetail") else ""
            stored.optString("log").takeIf { it.isNotEmpty() || exitDetail.isNotEmpty() }?.let { log ->
                // Only annotate existing excerpts. Keep the final process line intact and the local flags off the wire.
                val note = if (stored.has("exitMatched") && stored.optString("ended") == "gone") {
                    val exit = if (stored.optBoolean("exitMatched")) "unclassified exit" else "no matching exit"
                    val background = if (stored.optBoolean("lastBackground")) "yes" else "no"
                    "[Android exit history: $exit, last recorded in background: $background]\n" +
                        (if (exitDetail.isEmpty()) "" else "[Android's exit record: $exitDetail]\n")
                } else ""
                val phases = if (eligiblePlay(stored)) SteadyPlay.describe(stored.optJSONObject("playPhases")) else ""
                put("log", packLog(note + logText(log).takeLast(MAX_RAW_LOG - note.length - phases.length) + phases))
            }
            // Added 2026-11-24 (server migrations/0008-session-logs.sql): the id its whole log is posted under (SessionLogs).
            stored.optString("logId").takeIf { Regex("[0-9a-f]{32}").matches(it) }?.let { put("logId", it) }
            // Added 2026-12-05 (server migrations/0013-session-app.sql): the version the play ran on, not the sender's.
            stored.optString("appVersion").takeIf { Regex("[0-9A-Za-z.+-]{1,32}").matches(it) }?.let { put("appVersion", it) }
            if (stored.has("bgSeconds")) stored.optLong("bgSeconds", -1).takeIf { it >= 0 }?.let { put("bgSeconds", it.coerceAtMost(30L * 24 * 3600)) }
        }
    }

    /**
     * How a session ended (2026-11-14): quit; next (Joey64 restarted the process for another game or settings);
     * stuck (the core hung in a frame); and from Android's record of a process that ended without the game screen
     * closing: crash, anr (not responding), killed (Android ended it for memory or resources), closed (swiped away or
     * force stopped), signal (killed by a signal), gone (no record of why). Since 2026-12-09 (server migrations/0018):
     * frozen (FreezeCheck was sure the game had locked up) and gpu (the GPU stopped answering, the game screen closed).
     */
    val ENDED = listOf("quit", "next", "stuck", "crash", "anr", "killed", "closed", "signal", "gone", "frozen", "gpu")

    // Startup rotation needs this policy without initializing the report serializer and all its field tables.
    internal object Eligibility {
        /**
         * Endings that send the log excerpt with the session. closed since 2026-12-09 (crash capture audit, gap 2): swiping
         * the game away is how players end a freeze; one closed a minute or more into the background is left out as below.
         */
        val PROBLEM_ENDED = setOf("stuck", "crash", "anr", "killed", "signal", "gone", "closed", "frozen", "gpu")

        /** Endings Android gives a process it ends; one a minute or more into the background isn't a problem in play. */
        val BACKGROUND_ENDED = setOf("killed", "signal", "gone", "closed")
        const val BACKGROUND_S = 60L

        /** Android ended it in the background, [BACKGROUND_S] or more after the game screen left the front. */
        fun endedInBackground(o: JSONObject): Boolean = o.optString("ended") in BACKGROUND_ENDED && o.optLong("bgSeconds", -1) >= BACKGROUND_S

        /** Slow frames (over 33 ms, libretro_host noteFrameTime) that make a session one with dips: it sends the log excerpt. */
        const val DIP_FRAMES = 10L

        /**
         * A session that sends its log excerpt: a problem ending, a netplay room, dips, a game that didn't boot (kept by
         * [SessionTracker.keep] for its few frames: player report 185, 2026-11-30, Paper Mario drew 12 frames in 10 s and
         * came with nothing to read), or any session in a testing build.
         */
        fun wantsLog(o: JSONObject, testing: Boolean): Boolean =
            wantsFullLog(o, testing) || eligiblePlay(o)

        fun eligiblePlay(o: JSONObject): Boolean {
            val diag = o.optJSONObject("diagnostics")
            if (o.optString("ended") != "quit" || diag?.optString("exit") == "planned" ||
                diag?.optBoolean("background") == true || diag?.has("restart") == true) return false
            return (o.optBoolean("steadyPlayIssue") && o.optLong("seconds") >= 60) ||
                ((o.optBoolean("startupPlayIssue") || o.optBoolean("lowAverage")) &&
                    o.optLong("seconds") >= SessionTracker.MIN_SECONDS)
        }

        internal fun wantsFullLog(o: JSONObject, testing: Boolean): Boolean {
            if (testing || o.has("netplay")) return true
            if (o.optJSONObject("diagnostics")?.optString("exit") == "planned") return false
            return (o.optString("ended") in PROBLEM_ENDED && !endedInBackground(o)) ||
                o.optBoolean("playHang") ||
                o.optLong("slowFrames", 0) >= DIP_FRAMES || (o.has("frames") && o.optLong("frames") < SessionTracker.BOOT_FRAMES) ||
                // A suspected freeze (2026-12-09): the same picture for FreezeCheck.STILL_S at speed, sure or not.
                o.optLong("stillMaxSeconds", 0) >= FreezeCheck.STILL_S
        }
    }

    val PROBLEM_ENDED get() = Eligibility.PROBLEM_ENDED
    val BACKGROUND_ENDED get() = Eligibility.BACKGROUND_ENDED
    const val BACKGROUND_S = Eligibility.BACKGROUND_S
    const val DIP_FRAMES = Eligibility.DIP_FRAMES
    fun endedInBackground(o: JSONObject) = Eligibility.endedInBackground(o)
    fun wantsLog(o: JSONObject, testing: Boolean) = Eligibility.wantsLog(o, testing)
    private fun eligiblePlay(o: JSONObject) = Eligibility.eligiblePlay(o)
    internal fun wantsFullLog(o: JSONObject, testing: Boolean) = Eligibility.wantsFullLog(o, testing)

    /** Additional steady-play cases get at most one existing masked excerpt per pending batch. */
    internal fun excerptTargets(sessions: List<JSONObject>, testing: Boolean): List<JSONObject> {
        var extra = sessions.any { it.has("log") && !wantsFullLog(it, testing) }
        return sessions.filter {
            when {
                it.has("log") -> false
                wantsFullLog(it, testing) -> true
                extra || !wantsLog(it, testing) -> false
                else -> { extra = true; true }
            }
        }
    }

    /** The log field's most characters as the server takes it (validate.js: 16,000). */
    const val MAX_LOG = 16_000

    /** The excerpt's most characters before [packLog] (2026-11-18): packed, about a quarter of [MAX_LOG]. */
    const val MAX_RAW_LOG = 32_000

    /** Line breaks and tabs stay; other control characters go; at most [MAX_RAW_LOG], the end kept. */
    fun logText(s: String): String = s.replace("\r", "").replace(Regex("[\\u0000-\\u0008\\u000b-\\u001f\\u007f]"), " ").takeLast(MAX_RAW_LOG)

    /** The marker a packed log starts with: gzip, then base64 (devtools/report-log.py unpacks it). */
    const val PACKED = "gz1:"

    /**
     * [text] gzipped and in base64 behind [PACKED], so a session's log takes about a quarter of what it did and a report
     * holds several (the server takes it as it is: printable, at most [MAX_LOG]). Lines come off the front until it fits.
     */
    fun packLog(text: String): String {
        var t = text
        while (true) {
            val bytes = java.io.ByteArrayOutputStream()
            java.util.zip.GZIPOutputStream(bytes).use { it.write(t.toByteArray(Charsets.UTF_8)) }
            val packed = PACKED + java.util.Base64.getEncoder().encodeToString(bytes.toByteArray())
            if (packed.length <= MAX_LOG || t.isEmpty()) return packed
            val cut = t.length / 4
            t = t.indexOf('\n', cut).let { if (it < 0) "" else t.substring(it + 1) }
        }
    }

    /** [packLog] undone (tests; a log without [PACKED] is plain text from an older app). */
    fun unpackLog(s: String): String {
        if (!s.startsWith(PACKED)) return s
        val bytes = java.util.Base64.getDecoder().decode(s.substring(PACKED.length))
        return java.util.zip.GZIPInputStream(bytes.inputStream()).use { it.readBytes().toString(Charsets.UTF_8) }
    }

    /** The netplay part as the server takes it: known keys only, numbers in range (validate.js). */
    fun netplay(n: JSONObject): JSONObject? {
        val role = n.optString("role").takeIf { it == "host" || it == "join" } ?: return null
        return JSONObject().apply {
            put("role", role)
            for ((k, max) in NET_NUMBERS) if (n.has(k)) {
                val v = n.optDouble(k)
                if (!v.isNaN() && v >= 0) put(k, if (k in NET_DECIMAL) Math.min(v, max) else Math.min(v, max).toLong())
            }
            n.optString("end").takeIf { it in NetStats.ENDS }?.let { put("end", it) }
        }
    }

    private val NET_NUMBERS = listOf("me" to 4.0, "players" to 4.0, "delay" to 60.0, "delayMax" to 60.0, "pingAvg" to 10_000.0,
        "pingMax" to 10_000.0, "seconds" to 7 * 24 * 3600.0, "waits" to 1e6, "waitSeconds" to 7 * 24 * 3600.0,
        "pausedSeconds" to 7 * 24 * 3600.0, "outOfStep" to 1e6, "left" to 4.0)
    private val NET_DECIMAL = setOf("waitSeconds", "pausedSeconds")

    private val NUMBERS = listOf("frames" to 1e9, "framesTimed" to 1e9, "firstFrameMs" to 600_000.0, "p95Ms" to 100.0, "p99Ms" to 100.0,
        "slowFrames" to 1e9, "underruns" to 100_000.0, "lagMs" to 1000.0, "lagMaxMs" to 1000.0, "thermalMax" to 6.0, "headroomMax" to 10.0,
        "thermalDrops" to 1e6, "refreshHz" to 500.0, "cheats" to 1000.0, "workMs" to 200.0,
        // Added 2026-12-09 (server migrations/0018-session-freezes.sql).
        "hangs" to 1e6, "hangMaxMs" to 7 * 24 * 3600 * 1000.0, "stillMaxSeconds" to 7 * 24 * 3600.0, "frozenSeconds" to 7 * 24 * 3600.0)
    private val WHOLE = setOf("frames", "framesTimed", "firstFrameMs", "p95Ms", "p99Ms", "slowFrames", "underruns", "thermalMax", "thermalDrops", "refreshHz", "cheats",
        "hangs", "hangMaxMs", "stillMaxSeconds", "frozenSeconds")

    /** A setting's value without what the player named: their own shader, preset, overlay or picture is only said to be one. */
    internal fun kind(key: String, value: String): String = when {
        value.isEmpty() || com.joeysretro.joey64.video.SlangPack.isFrom(value) -> value
        key == "video.sides_image" || key == "video.overlay_image" -> "own"
        else -> OWN.firstOrNull { value.startsWith(it) }?.let { it + "own" } ?: value
    }
    private val OWN = listOf(com.joeysretro.joey64.video.Slang.PREFIX, com.joeysretro.joey64.video.Picture.PRESET,
        com.joeysretro.joey64.video.RaOverlay.PREFIX, com.joeysretro.joey64.video.RaOverlay.MATCH)

    /** At most 60 settings, names up to 48 characters, string values up to 64. */
    fun settings(o: JSONObject): JSONObject = JSONObject().apply {
        for (k in o.keys().asSequence().sorted().take(60)) {
            val name = clean(k, 48) ?: continue
            when (val v = o.get(k)) {
                is Boolean, is Int, is Long, is Double -> put(name, v)
                else -> clean(kind(k, v.toString()), 64)?.let { put(name, it) }
            }
        }
    }

    /** A game with no cover ("none") or one whose downloaded cover the user replaced ("replaced", with that [cover]). */
    fun cover(md5: String, kind: String, header: String?, title: String?, cover: String?): JSONObject? {
        val m = md5(md5) ?: return null
        return JSONObject().apply {
            put("type", if (kind == "none") "nocover" else "replaced")
            put("md5", m)
            header(header)?.let { put("header", it) }
            clean(title, 200)?.let { put("title", it) }
            if (kind != "none") put("cover", clean(cover, 64) ?: return null)
        }
    }

    /** An import's counts (ImportRecords), by name, as the server takes them (validate.js IMPORT_COUNTS). */
    val IMPORT_COUNTS = listOf("games", "inLibrary", "savesFound", "statesFound", "savesCopied", "statesCopied", "already", "replaced",
        "kept", "failed", "unmatched")
    /** FZ's layouts and RetroArch's (validate.js LAYOUTS). */
    val LAYOUTS = listOf("pergame", "flat", "mixed", "folders")

    /** The kinds of folder an import was given (validate.js PICKED), and the known folder names it saw (IMPORT_SEEN). */
    val IMPORT_PICKED = com.joeysretro.joey64.launcher.library.FolderLook.Picked.entries.map { it.id }
    val IMPORT_SEEN = com.joeysretro.joey64.launcher.library.FolderLook.Known.entries.map { it.key }
    /** The deepest a seen name can be; the looks end at 6. */
    const val IMPORT_DEEPEST = 9L

    /** A kept import record ([ImportRecords.record]) as the server takes it: known fields only, counts 0 to a million. */
    fun importEvent(stored: JSONObject): JSONObject? {
        val source = stored.optString("source").takeIf { it == "fz" || it == "retroarch" } ?: return null
        return JSONObject().apply {
            put("type", "import")
            put("source", source)
            stored.optString("layout").takeIf { it in LAYOUTS }?.let { put("layout", it) }
            for (k in IMPORT_COUNTS) if (stored.has(k)) stored.optLong(k, -1).takeIf { it >= 0 }?.let { put(k, it.coerceAtMost(1_000_000)) }
            // Why files failed (ImportRecords.reasons): up to 8 short lines, no names.
            stored.optJSONArray("failedWhy")?.let { a ->
                val l = (0 until minOf(a.length(), 8)).mapNotNull { a.optString(it).takeIf { s -> s.isNotBlank() }?.take(60) }
                if (l.isNotEmpty()) put("failedWhy", org.json.JSONArray(l))
            }
            // The picked folder (2026-12-23, migrations/0019); older Workers ignore these.
            stored.optString("picked").takeIf { it in IMPORT_PICKED }?.let { put("picked", it) }
            for (k in IMPORT_SEEN) stored.optLong(k, -1).takeIf { it in 1..IMPORT_DEEPEST }?.let { put(k, it) }
            if (stored.has("unusable")) stored.optLong("unusable", -1).takeIf { it >= 0 }?.let { put("unusable", it.coerceAtMost(1_000_000)) }
            (stored.opt("readFailed") as? Boolean)?.let { put("readFailed", it) }
        }
    }

    /**
     * The library scan's counts ([LibraryRecords]), as the server takes them (validate.js LIBRARY_COUNTS). "bios" (64DD IPL
     * dumps in the ROM folders, 2026-12-09) is sent ahead of the server: a Worker without its column leaves it out.
     */
    val LIBRARY_COUNTS = listOf("folders", "foldersSkipped", "files", "games", "notRoms", "bios", "failed", "otherFiles")

    /** A kept library record as the server takes it: known fields only, counts 0 to a million, the names as one JSON text. */
    fun libraryEvent(stored: JSONObject): JSONObject? {
        if (stored.optString("type") != "library") return null
        return JSONObject().apply {
            put("type", "library")
            for (k in LIBRARY_COUNTS) stored.optLong(k, -1).takeIf { it >= 0 }?.let { put(k, it.coerceAtMost(1_000_000)) }
            // Never names (2026-12-01): a record kept before then is made nameless here.
            stored.optJSONObject("names")?.let { LibraryRecords.nameless(it, stored).toString() }?.takeIf { it.length <= 8000 }?.let { put("names", it) }
            // How the scan went (2026-12-07, migrations/0015); older Workers ignore these
            stored.optString("outcome").takeIf { it in LIBRARY_OUTCOMES }?.let { put("outcome", it) }
            for ((k, max) in LIBRARY_SCAN) stored.optLong(k, -1).takeIf { it >= 0 }?.let { put(k, it.coerceAtMost(max)) }
            if (!stored.isNull("error")) put("error", LibraryRecords.safeScanError(stored.optString("error")))
        }
    }

    val LIBRARY_OUTCOMES = setOf("done", "failed", "running")
    /** How the scan went: the app's name and the most the server takes (validate.js LIBRARY_SCAN). */
    val LIBRARY_SCAN = listOf("read" to 1_000_000L, "done" to 1_000_000L, "total" to 1_000_000L, "readMs" to 1_000_000_000L,
        "sevenZ" to 1_000_000L, "heapMb" to 1_000_000L)

    /** A kept failed start ([StartFailRecords]) as the server takes it, with its header and its try's packed log excerpt. */
    fun startFailEvent(stored: JSONObject, header: String?, log: String?): JSONObject? {
        if (stored.optString("type") != "startfail") return null
        val m = md5(stored.optString("md5")) ?: return null
        val why = stored.optString("why").takeIf { it in listOf("unreadable", "refused", "stopped") } ?: return null
        return JSONObject().apply {
            put("type", "startfail"); put("md5", m); put("why", why)
            header(header)?.let { put("header", it) }
            stored.optString("format").takeIf { it in StartFailRecords.FORMATS }?.let { put("format", it) }
            log?.let { put("log", it) }
        }
    }

    fun crash(md5: String?, where: String, summary: String): JSONObject = JSONObject().apply {
        put("type", "crash")
        md5(md5)?.let { put("md5", it) }
        put("where", where)
        // Line breaks and tabs are fine in a summary; other control characters aren't.
        put("summary", summary.replace(Regex("[\\u0000-\\u0008\\u000b-\\u001f\\u007f]"), " ").take(2000).ifEmpty { "?" })
    }
}
