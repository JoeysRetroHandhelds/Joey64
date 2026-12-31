package com.joeysretro.joey64

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.util.Log
import com.joeysretro.joey64.reports.ReportFiles
import com.joeysretro.joey64.reports.ReportPrefs
import com.joeysretro.joey64.reports.ReportRetention
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Logging from the Kotlin side: logcat and the session log file, through the same native sink as the host's lines. */
object JLog {
    fun i(tag: String, msg: String) = line(Log.INFO, tag, msg)
    fun w(tag: String, msg: String) = line(Log.WARN, tag, msg)
    fun e(tag: String, msg: String) = line(Log.ERROR, tag, msg)
    /** The lines so far are in the session log: before this process ends itself, and before the file is read or measured. */
    fun flush() { try { NativeBridge.flushLog() } catch (e: LinkageError) {} }
    private fun line(prio: Int, tag: String, msg: String): Int {
        // LinkageError: no native library (UnsatisfiedLinkError), or NativeBridge couldn't load it (NoClassDefFoundError
        // in JVM unit tests, where android.util.Log is a stub that throws too).
        try { NativeBridge.log(prio, tag, msg) } catch (e: LinkageError) {
            try { Log.println(prio, tag, msg) } catch (e: RuntimeException) { println("$tag: $msg") }
        }
        return 0
    }
}

/**
 * The logs a tester sends us (2026-11-06).
 * Each process start is one session in files/logs/, named <yyyyMMdd-HHmmss>-<pid>:
 *  - `-app.log`: every line the app, the host and the core log, written by the native sink (joeylog.cpp), so nothing
 *    depends on logd's level filter (the Duo keeps no info lines). It opens with a header: build, core, device,
 *    battery and heat, the intent, and why the previous run ended.
 *  - `-system.log`: logcat for our pid, as logd keeps it: Java exceptions, libc and linker messages, driver lines
 *    (Granite, Mesa) that bypass our sink.
 *  - `-exit-<time>.txt` (+ `-exit-<time>.trace` / `.tombstone.pb`): an earlier run's end as Android recorded it
 *    (ApplicationExitInfo, Android 11+): crash, native crash, ANR, low memory, killed; Android 11+ adds the ANR's
 *    thread dump, Android 12+ a native crash's tombstone (protobuf).
 * Up to [KEEP] sessions are kept, favouring unstaged problem sessions. [zip] packs them for sending (Settings › About › Share logs).
 */
object LogFiles {
    private const val TAG = "Joey64"
    // 20 since 2026-11-14 (was 5): a whole evening of games, each its own process, so Share logs and the reports'
    // log excerpts still have the session a problem happened in (a netplay test evening was gone by the next day).
    private const val KEEP = 20
    private const val PREFS = "logfiles"
    private const val LAST_EXIT = "lastExitTime"
    private val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)

    private var started = false
    lateinit var session: String
        private set

    /** Where in this process's logs its header ends and the play on screen starts: other games may have been played before it. */
    class Play(val app: File, val headerEnd: Long, val appFrom: Long, val system: File, val systemFrom: Long)
    @Volatile var play: Play? = null
        private set
    private var headerEnd = 0L

    private fun playFrom(ctx: Context): Play {
        JLog.flush()
        val app = File(dir(ctx), "$session-app.log"); val system = File(dir(ctx), "$session-system.log")
        return Play(app, headerEnd, app.length(), system, system.length())
    }

    fun dir(ctx: Context) = File(ctx.filesDir, "logs").apply { mkdirs() }

    /** How many sessions are kept (one app log each). */
    fun sessionCount(ctx: Context) = dir(ctx).listFiles().orEmpty().count { it.name.endsWith("-app.log") }

    /**
     * Once per process, before anything else logs: the launcher's screen or the game's, whichever opens first. A later
     * call (the game started from the launcher) adds only its intent line to the session already open.
     */
    fun start(ctx: Context, intent: Intent?) {
        if (started) { play = playFrom(ctx); logIntent(intent); return }
        started = true
        ReportPrefs.firstLaunch(ctx)
        val dir = dir(ctx)
        session = "${stamp.format(Date())}-${Process.myPid()}"
        prune(dir) {
            val root = ReportFiles.dir(ctx)
            if (!File(root, "open").isDirectory && !File(root, "pending").isDirectory) return@prune emptySet()
            ReportRetention.protectedNames(root, ReportPrefs.onByDefault(BuildConfig.VERSION_NAME)) {
                when {
                    ReportPrefs.on(ctx) -> ReportRetention.Consent.ALL
                    ReportPrefs.once(ctx) -> ReportRetention.Consent.ONCE
                    else -> ReportRetention.Consent.OFF
                }
            }
        }
        NativeBridge.openLog(File(dir, "$session-app.log").absolutePath)
        captureLogcat(File(dir, "$session-system.log"))
        catchUncaught(ctx.applicationContext)
        header(ctx)
        JLog.flush()
        headerEnd = File(dir, "$session-app.log").length()
        previousExits(ctx, dir)
        play = playFrom(ctx)
        logIntent(intent)
    }

    /** Reserve one slot for this process. Only consult the report queue on actual rollover. */
    internal fun prune(dir: File, protectedNames: () -> Set<String>) {
        val sessions = java.util.TreeMap<String, MutableList<File>>()
        for (file in dir.listFiles().orEmpty()) {
            if (!file.isFile) continue
            // Same first three fields as split('-').take(3), without allocating the suffixes.
            val name = file.name
            var end = -1
            for (field in 1..3) {
                end = name.indexOf('-', end + 1)
                if (end < 0) break
            }
            val key = if (end < 0) name else name.substring(0, end)
            sessions.getOrPut(key) { ArrayList() }.add(file)
        }
        val drop = sessions.size - (KEEP - 1)
        if (drop <= 0) return
        val wanted = try { protectedNames() } catch (_: Exception) { emptySet() }
        val pinned = sessions.keys.filter { it in wanted }.takeLast(KEEP / 2)
        sessions.keys.filterNot { it in pinned }.take(drop).forEach { key ->
            sessions.getValue(key).forEach { it.delete() }
        }
    }

    /**
     * logcat for our pid only, streamed into the file by a child process. Android kills an app's whole process group
     * when the app dies, so the child goes with it.
     */
    private fun captureLogcat(out: File) {
        try {
            ProcessBuilder("logcat", "-v", "threadtime", "--pid=${Process.myPid()}")
                .redirectErrorStream(true).redirectOutput(out).start()
        } catch (e: Exception) {
            JLog.e(TAG, "log: logcat capture failed: $e")
        }
    }

    private fun catchUncaught(app: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            // The game's save RAM first (2026-11-13, crash flush): it's written every ~2 s, so a save made just
            // before the crash would go with the process.
            try { NativeBridge.crashFlush() } catch (x: Throwable) {}
            try {
                val stack = Log.getStackTraceString(e)
                com.joeysretro.joey64.reports.ReportSender.keepJavaCrash(app, stack)
                JLog.e(TAG, "uncaught exception on thread ${t.name}:\n$stack")
                JLog.flush()
            } catch (_: Throwable) {}
            try { com.joeysretro.joey64.reports.CrashPosts.awaitExisting() } catch (_: Throwable) {}
            previous?.uncaughtException(t, e)
        }
    }

    private fun header(ctx: Context) {
        val pkg = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        @Suppress("DEPRECATION") val code = if (Build.VERSION.SDK_INT >= 28) pkg.longVersionCode else pkg.versionCode.toLong()
        JLog.i(TAG, "log: session $session")
        JLog.i(TAG, "build: ${ctx.packageName} ${pkg.versionName} ($code), commit ${BuildConfig.GIT_COMMIT}" +
            (if (BuildConfig.GIT_DIRTY) " + uncommitted changes" else "") +
            ", ${if (BuildConfig.DEBUG) "debug" else "release"}, built ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(BuildConfig.BUILD_TIME))}" +
            ", installed ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(pkg.lastUpdateTime))}")
        val core = try { ctx.assets.open("core-version.txt").bufferedReader().readText().trim() } catch (e: Exception) { "core-version.txt missing" }
        core.lines().forEach { JLog.i(TAG, "core: $it") }
        val soc = if (Build.VERSION.SDK_INT >= 31) ", SoC ${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else ""
        JLog.i(TAG, "device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}, ${Build.PRODUCT})$soc, board ${Build.BOARD}, hardware ${Build.HARDWARE}")
        JLog.i(TAG, "android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}), security patch ${Build.VERSION.SECURITY_PATCH}, build ${Build.FINGERPRINT}")
        JLog.i(TAG, "cpu: ${Runtime.getRuntime().availableProcessors()} cores, " + cpuMaxFreqs() + ", ABIs ${Build.SUPPORTED_ABIS.joinToString()}")
        val am = ctx.getSystemService(ActivityManager::class.java)
        val mem = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        JLog.i(TAG, "memory: ${mem.totalMem shr 20} MB total, ${mem.availMem shr 20} MB free, low ${mem.lowMemory}, app limit ${am.memoryClass}/${am.largeMemoryClass} MB")
        val storage = ctx.filesDir.usableSpace shr 20
        JLog.i(TAG, "storage: $storage MB free for app data")
        val bat = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (bat != null) {
            val level = bat.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / maxOf(1, bat.getIntExtra(BatteryManager.EXTRA_SCALE, 100))
            val plugged = bat.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            JLog.i(TAG, "battery: $level%, ${if (plugged) "charging" else "on battery"}, ${bat.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10.0} C")
        }
        val pm = ctx.getSystemService(PowerManager::class.java)
        JLog.i(TAG, "power: thermal status ${pm.currentThermalStatus}, power save ${pm.isPowerSaveMode}, sustained mode supported ${pm.isSustainedPerformanceModeSupported}")
        @Suppress("DEPRECATION") val display = (ctx.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager).defaultDisplay
        JLog.i(TAG, "display: ${display.mode.physicalWidth}x${display.mode.physicalHeight} at ${display.mode.refreshRate} Hz, modes " +
            display.supportedModes.joinToString { "%.0f".format(it.refreshRate) } + animations(ctx))
    }

    /** Android's animation speed, when it isn't the usual 1 (0 = "Remove animations"). */
    private fun animations(ctx: Context): String {
        val scale = android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        return if (scale == 1f) "" else ", animations at ${scale}x"
    }

    private fun logIntent(intent: Intent?) {
        if (intent == null) return
        // Share logs sends these: folder names and other players' addresses stay out (code audit 3, p1 L4).
        val extras = intent.extras?.keySet()?.joinToString { k -> "$k=${LogMask.extra(k, @Suppress("DEPRECATION") intent.extras?.get(k))}" } ?: "none"
        JLog.i(TAG, "intent: action ${intent.action}, data ${intent.data?.let { LogMask.uri(it.toString()) }}, type ${intent.type}, extras $extras")
    }

    private fun cpuMaxFreqs(): String {
        val f = (0 until Runtime.getRuntime().availableProcessors()).map { i ->
            try { File("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq").readText().trim().toLong() / 1000 } catch (e: Exception) { 0L }
        }
        return "max MHz " + f.joinToString("/")
    }

    /** Earlier runs' ends that Android recorded and we have not saved yet. */
    private fun previousExits(ctx: Context, dir: File) {
        if (Build.VERSION.SDK_INT < 30) { JLog.i(TAG, "previous exits: needs Android 11"); return }
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val seen = prefs.getLong(LAST_EXIT, 0L)
        val am = ctx.getSystemService(ActivityManager::class.java)
        val exits = try { am.getHistoricalProcessExitReasons(null, 0, 10) } catch (e: Exception) { JLog.e(TAG, "previous exits: $e"); return }
        val fresh = exits.filter { it.timestamp > seen }.sortedBy { it.timestamp }
        if (exits.isEmpty()) JLog.i(TAG, "previous exits: none recorded")
        exits.firstOrNull()?.let { JLog.i(TAG, "previous exit: ${describe(it)}") }
        for (x in fresh) {
            val name = "$session-exit-${stamp.format(Date(x.timestamp))}"
            // A full disk mustn't crash every start: an exit that can't be written is logged and skipped, and
            // LAST_EXIT is still saved below (code audit 4, A-M2).
            val trace = try {
                File(dir, "$name.txt").writeText(describe(x) + "\n")
                val t = try { x.traceInputStream } catch (e: Exception) { null }
                if (t != null) {
                    val ext = if (x.reason == ApplicationExitInfo.REASON_CRASH_NATIVE) "tombstone.pb" else "trace"
                    t.use { copy(it, File(dir, "$name.$ext")) }
                }
                t
            } catch (e: Exception) { JLog.e(TAG, "previous exit not saved: $e"); null }
            if (x.reason in listOf(ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE,
                    ApplicationExitInfo.REASON_ANR, ApplicationExitInfo.REASON_LOW_MEMORY, ApplicationExitInfo.REASON_INITIALIZATION_FAILURE))
                JLog.w(TAG, "previous run ended badly: ${describe(x)}" + if (trace != null) " (trace saved)" else "")
        }
        exits.maxOfOrNull { it.timestamp }?.let { if (it > seen) prefs.edit().putLong(LAST_EXIT, it).apply() }
    }

    @androidx.annotation.RequiresApi(30)
    private fun describe(x: ApplicationExitInfo): String {
        val reason = when (x.reason) {
            ApplicationExitInfo.REASON_ANR -> "ANR (not responding)"
            ApplicationExitInfo.REASON_CRASH -> "crash (Java)"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash"
            ApplicationExitInfo.REASON_EXIT_SELF -> "exited itself"
            ApplicationExitInfo.REASON_LOW_MEMORY -> "killed for low memory"
            ApplicationExitInfo.REASON_SIGNALED -> "killed by signal"
            ApplicationExitInfo.REASON_USER_REQUESTED -> "stopped by the user"
            ApplicationExitInfo.REASON_USER_STOPPED -> "user stopped"
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "excessive resource use"
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "initialization failure"
            ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "dependency died"
            ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "permission change"
            else -> "reason ${x.reason}"
        }
        return "${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(x.timestamp))} pid ${x.pid} ${x.processName}: $reason, " +
            "status ${x.status}, importance ${x.importance}, pss ${x.pss / 1024} MB, rss ${x.rss / 1024} MB, \"${x.description ?: ""}\""
    }

    private fun copy(input: InputStream, out: File) = out.outputStream().use { input.copyTo(it) }

    /**
     * All kept sessions in one zip (cacheDir/share/joey64-logs-<time>.zip, which the FileProvider shares), for sending.
     * Each zip gets its own name, written beside it and renamed in when finished: every share used to rewrite one
     * joey64-logs.zip, so a second Share (or the debug log zip) truncated the file a mail or chat app was still reading
     * (they read the attachment when they send), and a player's zip arrived without its closing index (11-28). Zips
     * over a day old go; younger ones may still be on their way.
     */
    fun zip(ctx: Context): File = JLog.flush().let { zipTo(File(ctx.cacheDir, "share"), dir(ctx), System.currentTimeMillis()) }

    /** [zip]'s work: [logs]' files into a new zip in [share], named for [now]. */
    internal fun zipTo(share: File, logs: File, now: Long): File {
        share.mkdirs()
        share.listFiles().orEmpty()
            // A .part another zip is still writing stays (audit 0.2.10 Low 1): only ones left from a call that died.
            .filter { it.name.startsWith("joey64-logs") && now - it.lastModified() > (if (it.name.endsWith(".part")) PART_STALE_MS else ZIP_KEEP_MS) }
            .forEach { it.delete() }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(now))
        var out = File(share, "joey64-logs-$stamp.zip")
        var n = 2
        // Two calls in one second (debug LOGS + Share logs) each claim their own name: the .part is created atomically.
        while (out.exists() || !File(share, out.name + ".part").createNewFile()) out = File(share, "joey64-logs-$stamp-${n++}.zip")
        val part = File(share, out.name + ".part")
        ZipOutputStream(part.outputStream()).use { z ->
            logs.listFiles().orEmpty().filter { it.isFile }.sortedBy { it.name }.forEach { f ->
                // A log pruned or rotated away since the listing is left out, not the end of the zip.
                val input = try { f.inputStream() } catch (e: java.io.FileNotFoundException) { return@forEach }
                z.putNextEntry(ZipEntry("logs/${f.name}"))
                input.use { it.copyTo(z) }
                z.closeEntry()
            }
        }
        if (!part.renameTo(out)) { part.delete(); throw java.io.IOException("can't name the log zip ${out.name}") }
        return out
    }

    private const val ZIP_KEEP_MS = 24 * 60 * 60 * 1000L
    /** A .part this old was left by a zip that died (a whole zip takes seconds). */
    private const val PART_STALE_MS = 10 * 60 * 1000L
}
