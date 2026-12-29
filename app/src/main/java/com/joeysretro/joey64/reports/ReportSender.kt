package com.joeysretro.joey64.reports

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.data.LibraryDb
import com.joeysretro.joey64.launcher.update.AppUpdates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import org.json.JSONObject
import com.joeysretro.joey64.reports.CrashEvidence.Exit
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Sends what's waiting, at most once a day (UTC), when the library comes to the front and Send reports
 * is on. Each report is one device part and its events: sessions are grouped by the GPU and driver
 * they ran on (Settings can change the driver), covers and crashes go with the first. Anything the
 * server didn't take for a reason that may pass (offline, busy, 429) waits for the next time the library
 * opens. Only a report the server took counts as the day's: nothing to send doesn't use it up.
 */
object ReportSender {
    private const val TAG = "Joey64Reports"
    const val SERVER = "https://joey64-reports.joeysretrohandhelds.workers.dev"
    /**
     * Reports a day the server takes from one install (server/reports/src/store.js, PER_INSTALL_DAY): one send may post
     * this many, more than one for a GPU and driver when its sessions don't fit in
     * one (2026-11-18: one report a day held about 3 sessions with their logs).
     */
    internal const val MAX_REPORTS = 6
    private const val MAX_COVERS = 150

    private val sending = java.util.concurrent.atomic.AtomicBoolean(false)

    private val delivery = Mutex()

    /** Reserve the first sweep before the library can schedule the normal report. No main-thread network. */
    fun startCrashDelivery(app: Context) {
        if (!ReportPrefs.on(app) || !delivery.tryLock()) return
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (!ReportPrefs.on(app)) return@launch
                capture(app, false)
                if (File(ReportFiles.dir(app), "crashes").listFiles().orEmpty().any { it.name.endsWith(".json") })
                    postReports(app, false, emptyList(), emptyMap(), Extras(), urgent = true)
            } catch (e: Exception) {
                JLog.w(TAG, "crash reports: $e")
            } finally {
                delivery.unlock()
            }
        }
    }

    private fun capture(ctx: Context, once: Boolean) {
        val seen = CrashEvidence.Seen(File(ReportFiles.dir(ctx), "seen.json"), ReportPrefs.exitsAfter(ctx))
        sweepOpen(ctx, exits(ctx, once, seen), once, seen)
    }

    fun today(): String = LocalDate.now(ZoneOffset.UTC).toString()

    /** What Send now says after a press (feedback1 screen 7). */
    /** DayLimit: the server took its day's share (429 "enough for today", "full for today", "enough from this address
     *  today"); the rest wait for the next UTC day. Send now said "no internet" for it (Thor 2026-11-17, report 57). */
    /** SlowDown: the server's per-address limit (429 "slow down", 10 posts a minute, wrangler.toml PER_IP). */
    enum class Outcome { Sent, NothingToSend, Failed, DayLimit, SlowDown }

    /** A 429 body that means a limit for the rest of the server's day (src/index.js), not "slow down". */
    internal fun isDayLimit(code: Int, body: String?): Boolean =
        code == 429 && body != null && body.trim().let { it.endsWith("today") }

    /** A 429 for posting too often from one address: it passes within a minute. */
    internal fun isSlowDown(code: Int, body: String?): Boolean = code == 429 && body?.trim() == "slow down"

    /** [force]: send now even if a report went today (Send reports › Send now, and debug builds). */
    suspend fun maybeSend(ctx: Context, force: Boolean = false): Outcome? = withContext(Dispatchers.IO) {
        // Send reports off with a one-off asked for (ReportPrefs.once): that play's sessions go at once, nothing else,
        // and what's kept is cleared after, as Off does.
        val once = !ReportPrefs.on(ctx) && ReportPrefs.once(ctx)
        if (!ReportPrefs.on(ctx) && !once) return@withContext null
        if (!sending.compareAndSet(false, true)) return@withContext null
        try {
            delivery.lock()
            try {
                if (once && !ReportPrefs.once(ctx) || !once && !ReportPrefs.on(ctx)) return@withContext null
                ordinary(ctx, once, force)
            } finally { delivery.unlock() }
        } finally { sending.set(false) }
    }

    private fun ordinary(ctx: Context, once: Boolean, force: Boolean): Outcome? {
        return try {
            // Capture before Android's bounded history or log rotation can evict the evidence.
            capture(ctx, once)
            val sessions = prepareSessions(ctx, once)
            if (!force && !once && ReportPrefs.lastSentDay(ctx) == today()) {
                SessionLogs.uploadReady(ctx, base(ctx))
                return null
            }
            send(ctx, once, sessions).also {
                if (once && (it == Outcome.Sent || it == Outcome.NothingToSend) && !ReportPrefs.on(ctx) &&
                    ReportFiles.pending(ctx).listFiles().isNullOrEmpty() && ReportFiles.open(ctx).listFiles().isNullOrEmpty() &&
                    !SessionLogs.hasReady(ctx)) {
                    ReportPrefs.setOnce(ctx, false)
                    ReportFiles.clear(ctx)
                }
            }
        } catch (e: Exception) { JLog.w(TAG, "reports: $e"); Outcome.Failed } finally {
            if (!ReportPrefs.on(ctx) && !ReportPrefs.once(ctx)) ReportFiles.clear(ctx)
        }
    }

    /** The GPU as the system's Vulkan driver names it, for a report sent before any game has run here: the game screen
     *  writes report_gpu, so a first report (covers only) went with none (report 24, an Odin 2, 2026-11-14). No driver
     *  has run yet, so the driver stays empty. The game screen probes the same way in this process at every start. */
    private fun systemGpu(): String = try {
        if (com.joeysretro.joey64.MainActivity.gameRunning) "" else
            com.joeysretro.joey64.NativeBridge.probeVulkan(false).split('|', limit = 6).getOrNull(4).orEmpty().replace("(TM) ", "")
    } catch (e: Throwable) { JLog.w(TAG, "reports: no GPU name ($e)"); "" }

    private fun prepareSessions(ctx: Context, once: Boolean): List<Pair<File, JSONObject>> {
        val sessions = CrashEvidence.pending(ReportFiles.pending(ctx)).filter { (_, o) -> !once || o.optBoolean("onceOnly") }
        // A session that ended badly, played in a netplay room or had dips takes its process's log excerpt with it
        // (2026-11-14, dips 2026-11-15), and in a testing build every session does (2026-11-12 night: any session,
        // at least for the beginning); read now while LogFiles still has it ("<time>-<pid>.json" names the process).
        for ((f, o) in sessions) CrashEvidence.identify(f, o)
        val testing = com.joeysretro.joey64.launcher.update.Releases.isTesting(com.joeysretro.joey64.BuildConfig.VERSION_NAME)
        val raNames = ReportPrefs.maskNames(ctx)
        val excerpts = ReportJson.excerptTargets(sessions.map { it.second }, testing)
        for ((f, o) in sessions) if (o in excerpts) {
            val pid = o.optInt("pid")
            val logName = o.optString("logName")
            val names = o.optJSONArray("maskNames")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty() + raNames
            logExcerpt(ctx, pid, names, logName)?.let { o.put("log", it); ReportFiles.write(f, o.toString()) }
        }
        // And the whole log (2026-11-24): the same sessions get an id and their process's logs, cleaned and gzipped,
        // posted after the report is taken. One id a process: its sessions share the log.
        val logIds = HashMap<String, String?>()
        for ((f, o) in sessions) if (!o.has("logId") && ReportJson.wantsFullLog(o, testing)) {
            val pid = o.optInt("pid")
            val logName = o.optString("logName")
            val names = o.optJSONArray("maskNames")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty() + raNames
            val id = logIds.getOrPut(logName) { SessionLogs.prepare(ctx, pid, names, logName) } ?: continue
            o.put("logId", id)
            ReportFiles.write(f, o.toString())
        }
        return sessions
    }

    private fun send(ctx: Context, once: Boolean, sessions: List<Pair<File, JSONObject>>): Outcome {
        val raNames = ReportPrefs.maskNames(ctx)
        val db = LibraryDb.get(ctx)
        val headers = db.headersOf(sessions.mapNotNull { ReportJson.md5(it.second.optString("md5")) }.toSet())

        val sentCovers = ReportFiles.coversSent(ctx).takeIf { it.exists() }?.readLines()?.toHashSet() ?: hashSetOf()
        val covers = db.coverReports().map { it to "${it.md5} ${it.kind} ${it.cover ?: ""}" }.filter { it.second !in sentCovers }.take(MAX_COVERS)
        val coverEvents = covers.mapNotNull { (c, key) -> ReportJson.cover(c.md5, c.kind, c.header, c.title, c.cover)?.let { it to key } }

        // Imports (ImportRecords), oldest first, ride with the first report after the crashes.
        val imports = if (once) emptyList() else ImportRecords.waiting(ctx).mapNotNull { (f, o) ->
            ReportJson.importEvent(o)?.let { f to it } ?: run { f.delete(); null }
        }

        // Games that didn't start (StartFailRecords), with the first report too, each with its try's log excerpt.
        val startFails = if (once) emptyList() else StartFailRecords.waiting(ctx).let { l ->
            val heads = LibraryDb.get(ctx).headersOf(l.mapNotNull { ReportJson.md5(it.second.optString("md5")) }.toSet())
            l.mapNotNull { (f, o) ->
                val log = StartFailRecords.pidOf(f)?.let { logExcerpt(ctx, it, raNames, o.optString("logName"), o.optString("until").ifEmpty { null }) }
                ReportJson.startFailEvent(o, heads[o.optString("md5")], log)?.let { f to it } ?: run { f.delete(); null }
            }
        }

        // The library scan (LibraryRecords), with the first report too.
        val library = if (once) null else LibraryRecords.waiting(ctx)?.let { o -> ReportJson.libraryEvent(o.record)?.let { o to it } }

        return postReports(ctx, once, sessions, headers, Extras(imports + startFails, library, coverEvents))
    }

    private fun postReports(ctx: Context, once: Boolean, sessions: List<Pair<File, JSONObject>>,
                            headers: Map<String, String>, extras: Extras, urgent: Boolean = false): Outcome {
        val devicePrefs = ctx.getSharedPreferences("device", Context.MODE_PRIVATE)
        val app = AppUpdates.installedVersion(ctx)
        val outcome = deliver(
            root = ReportFiles.dir(ctx), once = once, sessions = sessions, headers = headers,
            install = ReportPrefs.install(ctx), app = app, core = core(ctx),
            extras = extras,
            fallback = {
                devicePrefs.getString("report_gpu", "").orEmpty().ifEmpty { if (urgent) "" else systemGpu() } to
                    devicePrefs.getString("report_driver", "").orEmpty()
            },
            deviceFor = { gpuDriver ->
                val screen = mainScreen(ctx)
                // No Vulkan GPU: the GL renderer the game screen last read names the chip instead.
                val noVulkan = gpuDriver.first.isEmpty()
                ReportJson.Device(Build.MANUFACTURER, Build.MODEL, if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else null,
                    gpuDriver.first.ifEmpty { null }, gpuDriver.second.ifEmpty { null }, Build.VERSION.SDK_INT,
                    screen?.first, screen?.second, screen?.third, Build.BOARD, Build.HARDWARE,
                    if (noVulkan) devicePrefs.getString("report_gl", null) else null,
                    if (noVulkan) devicePrefs.getString("report_glver", null) else null,
                    com.joeysretro.joey64.video.Hdr.screen?.let { s ->
                        ReportJson.hdr(s, com.joeysretro.joey64.video.HdrStore(ctx).of(s),
                            com.joeysretro.joey64.video.VideoStore(ctx).forGame(null).on(com.joeysretro.joey64.video.VideoKey.Hdr), com.joeysretro.joey64.video.Hdr.setting(ctx))
                    })
            },
            allowed = { if (once) ReportPrefs.once(ctx) else ReportPrefs.on(ctx) },
            sendBody = { post(base(ctx), app, it) },
            librarySent = { snapshot, code -> LibraryRecords.finish(ctx, snapshot, code) },
            log = { JLog.i(TAG, it) },
            reserve = { !urgent || ReportPrefs.reserveCrashPost(ctx) }
        )
        if (urgent) return outcome
        if (outcome == Outcome.Sent) ReportPrefs.setLastSentDay(ctx, today())
        if (outcome != Outcome.DayLimit) try { SessionLogs.uploadReady(ctx, base(ctx)) }
        catch (e: Exception) { JLog.w(TAG, "reports: whole logs: $e") }
        return outcome
    }

    internal data class Extras(
        val imports: List<Pair<File, JSONObject>> = emptyList(),
        val library: Pair<LibraryRecords.Pending, JSONObject>? = null,
        val covers: List<Pair<JSONObject, String>> = emptyList()
    )

    internal data class Response(val code: Int, val error: String? = null)

    /** Shared by the Android sender and the host smoke test. Consent is rechecked before each POST. */
    internal fun deliver(
        root: File, once: Boolean, sessions: List<Pair<File, JSONObject>>, headers: Map<String, String>,
        install: String, app: String, core: String?, extras: Extras,
        fallback: () -> Pair<String, String>, deviceFor: (Pair<String, String>) -> ReportJson.Device,
        allowed: () -> Boolean, sendBody: (String) -> Response, librarySent: (LibraryRecords.Pending, Int) -> Unit,
        log: (String) -> Unit, reserve: () -> Boolean = { true }
    ): Outcome {
        var anyEvents = false
        var failed = false
        var dayLimit = false
        var slowDown = false
        var crashes = if (once) emptyList() else CrashEvidence.pending(File(root, "crashes"))
        val candidates = if (once) sessions.filter { it.second.optBoolean("onceOnly") } else sessions
        val (imports, library, coverEvents) = if (once) Extras() else extras
        val groups = candidates.groupBy { it.second.optString("gpu") to it.second.optString("driver") }
            .entries.sortedByDescending { e -> e.value.maxOf { it.first.name } }
        val plan = groups.map { it.key to it.value }.ifEmpty { listOf(fallback() to emptyList()) }
        var anySent = false
        // Each report: one GPU and driver's sessions. What doesn't fit goes in the next report straight after (same GPU and
        // driver), up to the server's [MAX_REPORTS] a day; the rest wait for the next day.
        val queue = ArrayDeque(plan)
        var posted = 0
        // Keep isolation across process restarts and the two-post urgent budget.
        val split = File(root, "split-crashes")
        var extrasPending = true
        // Covers go after the sessions; those that don't fit ride in the next report with room, or one of their own.
        var coversLeft = coverEvents
        while ((queue.isNotEmpty() || coversLeft.isNotEmpty() || crashes.isNotEmpty()) && posted < MAX_REPORTS) {
            val single = crashes.isNotEmpty() && split.exists()
            val i = if (extrasPending && !single) 0 else 1
            val (gpuDriver, group) = (if (single) null else queue.removeFirstOrNull()) ?: (plan.first().first to emptyList())
            val crashesHere = crashes.take(if (single) 1 else ReportJson.MAX_EVENTS / 4)
            val importsHere = if (i == 0) imports.take(ReportJson.MAX_EVENTS / 4) else emptyList()
            val libraryHere = if (i == 0) listOfNotNull(library) else emptyList()
            val first = crashesHere.size + importsHere.size + libraryHere.size
            val coversHere = if (single) emptyList() else coversLeft.take((ReportJson.MAX_EVENTS - first).coerceAtLeast(0))
            val sessionEvents = group.mapNotNull { (f, o) -> ReportJson.session(o, headers[o.optString("md5")])?.let { f to it } }
                .take((ReportJson.MAX_EVENTS - first - coversHere.size).coerceAtLeast(0))
            // Crashes, imports, then sessions oldest first, then covers: what doesn't fit waits for the next report, from the end.
            val events = crashesHere.map { it.second } + importsHere.map { it.second } + libraryHere.map { it.second } + sessionEvents.map { it.second } + coversHere.map { it.first }
            if (events.isEmpty()) continue
            anyEvents = true
            val device = deviceFor(gpuDriver)
            val keep = fitting(ReportJson.report(install, app, core, device, emptyList()).toString(), events)
            val sentCrashes = crashesHere.take(keep)
            val sentImports = importsHere.take((keep - crashesHere.size).coerceAtLeast(0))
            val sentLibrary = libraryHere.take((keep - crashesHere.size - importsHere.size).coerceAtLeast(0))
            val sentSessions = sessionEvents.take((keep - first).coerceAtLeast(0))
            val sentCovers = coversHere.take((keep - first - sessionEvents.size).coerceAtLeast(0))
            var body = ReportJson.report(install, app, core, device, events.take(keep)).toString()
            if (body.toByteArray().size > MAX_BODY && keep == 1) {
                // A very long escaped log may exceed the budget. Keep it locally and use the whole-log reference.
                val small = JSONObject(events.first().toString()).apply { remove("log") }
                body = ReportJson.report(install, app, core, device, listOf(small)).toString()
                if (body.toByteArray().size > MAX_BODY) return Outcome.Failed
            }
            if (!allowed() || !reserve() || !allowed()) return Outcome.Failed
            val (code, lastError) = if (sentCrashes.isEmpty()) sendBody(body) else CrashPosts.posting { sendBody(body) }
            posted++
            if (code == 400 && sentCrashes.isNotEmpty() && allowed()) {
                if (sentCrashes.size == 1 && keep == 1) {
                    val file = sentCrashes.single().first
                    val refused = File(root, "refused")
                    refused.mkdirs()
                    if (!file.renameTo(File(refused, file.name))) return Outcome.Failed
                    CrashPosts.trim(refused)
                    crashes = crashes.drop(1)
                    log("reports: set aside one refused crash")
                    if (crashes.isEmpty()) split.delete()
                } else {
                    ReportFiles.write(split, "1")
                    queue.addFirst(gpuDriver to group)
                }
                continue
            }
            log("reports: sent ${sentSessions.size} sessions, ${sentCovers.size} covers" + (if (i == 0) ", ${sentCrashes.size} crashes, ${sentImports.size} imports" else "") +
                (if (keep < events.size) " (${events.size - keep} more wait: over ${MAX_BODY / 1024} KB)" else "") + ": $code")
            if (code == 204) {
                CrashEvidence.acknowledge(crashesHere, keep, code)
                crashes = crashes.drop(sentCrashes.size)
                if (crashes.isEmpty() && !once) split.delete()
                if (!single) extrasPending = false
                for ((_, ev) in sentSessions) ev.optString("logId").takeIf { it.isNotEmpty() }?.let { SessionLogs.reportDone(File(root, "logs"), it, once) }
                sentSessions.forEach { it.first.delete() }
                sentImports.forEach { it.first.delete() }
                sentLibrary.forEach { librarySent(it.first, code) }
                if (sentCovers.isNotEmpty()) File(root, "covers-sent.txt").appendText(sentCovers.joinToString("") { it.second + "\n" })
                coversLeft = coversLeft.drop(sentCovers.size)
                // A report that took no covers though some are left (one too big alone): they wait, or this loops.
                if (sentCovers.isEmpty() && sentSessions.isEmpty() && sentImports.isEmpty() && sentLibrary.isEmpty() && sentCrashes.isEmpty()) coversLeft = emptyList()
                anySent = true
                // This GPU and driver's sessions that didn't fit: the next report, now.
                val sentFiles = sentSessions.map { it.first }.toSet()
                val left = group.filter { it.first !in sentFiles && it.first.exists() }
                if (left.isNotEmpty() && (sentSessions.isNotEmpty() || first > 0 || sentCovers.isNotEmpty())) queue.addFirst(gpuDriver to left)
            } else {
                failed = true
                if (isDayLimit(code, lastError)) { dayLimit = true; log("reports: the server's limit for today (${lastError?.trim()}): the rest go tomorrow") }
                else if (isSlowDown(code, lastError)) { slowDown = true; log("reports: sending too often from this address: try again in a minute") }
                break
            }
        }
        return when { dayLimit -> Outcome.DayLimit; slowDown -> Outcome.SlowDown; failed -> Outcome.Failed; anySent -> Outcome.Sent; !anyEvents -> Outcome.NothingToSend; else -> Outcome.Sent }
    }

    /** The server takes at most 64 KB a report (server/reports/src/validate.js, MAX_BYTES); a report stays under this. */
    const val MAX_BODY = 60 * 1024

    /**
     * Number of events in the longest prefix fitting the body budget. A single oversize event is handled separately.
     */
    internal fun fitting(empty: String, events: List<JSONObject>, max: Int = MAX_BODY): Int {
        var total = empty.toByteArray().size
        for ((n, e) in events.withIndex()) {
            total += e.toString().toByteArray().size + 1 // and the comma before the next
            if (total > max) return maxOf(n, 1)
        }
        return events.size
    }

    /** The base address: the server, or in debug builds files/dev_reports_base (a local wrangler dev through adb reverse). */
    internal fun base(ctx: Context): String {
        if (com.joeysretro.joey64.BuildConfig.DEBUG) File(ctx.filesDir, "dev_reports_base").takeIf { it.exists() }?.readText()?.trim()?.takeIf { it.isNotEmpty() }?.let { return it.trimEnd('/') }
        return SERVER
    }

    internal fun post(base: String, app: String, body: String): Response {
        val url = URL(base + "/v1/report")
        val c = (if (url.host == "127.0.0.1") url.openConnection(java.net.Proxy.NO_PROXY)
            else url.openConnection()) as HttpURLConnection
        return try {
            c.instanceFollowRedirects = false
            c.requestMethod = "POST"
            c.connectTimeout = 15_000; c.readTimeout = 15_000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("User-Agent", "Joey64/$app")
            c.outputStream.use { it.write(body.toByteArray()) }
            val code = c.responseCode
            val error = if (code >= 400) c.errorStream?.use { it.readNBytesCompat(200).toString(Charsets.UTF_8) } else null
            Response(code, error)
        } catch (_: java.io.IOException) {
            Response(-1)
        } finally { c.disconnect() }
    }

    /** The bundled core as About shows it: "dd 0ac9d17". */
    internal fun core(ctx: Context): String? {
        val lines = try { ctx.assets.open("core-version.txt").bufferedReader().readLines() } catch (e: Exception) { return null }
        fun field(k: String) = lines.firstOrNull { it.startsWith("$k:") }?.substringAfter(':')?.trim().orEmpty()
        return listOf(field("branch"), field("commit").substringBefore(' ').take(7)).filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { null }
    }

    /** Exit history exists from Android 11 (API 30): below it nothing is read or sent from it, and [read] isn't called. */
    internal fun <T> fromApi30(sdk: Int, read: () -> List<T>): List<T> = if (sdk >= 30) read() else emptyList()

    private fun exits(ctx: Context, once: Boolean, seen: CrashEvidence.Seen): List<Exit> {
        val since = ReportPrefs.exitsAfter(ctx)
        val root = ReportFiles.dir(ctx)
        val stacks = if (once) emptyList() else CrashEvidence.stacks(root, since)
        val receipts = CrashEvidence.pending(File(root, "java-seen"))
        val now = System.currentTimeMillis()
        receipts.filter { now - it.second.optLong("at") > 30L * 86400000 }.forEach { it.first.delete() }
        val used = mutableSetOf<File>()
        val records = fromApi30(Build.VERSION.SDK_INT) {
            if (Build.VERSION.SDK_INT >= 30) historyExits(ctx, once, seen, stacks, receipts, used, now) else emptyList()
        }
        // An uncaught exception is evidence even on Android 10 or an OEM with no exit history.
        return records + stacks.filter { it.first !in used }.map { (f, o) ->
            Exit(o.getInt("pid"), o.optString("process"), o.getLong("at"), "crash", "crash", "java",
                summary = "crash (Java)\n" + cleanText(CrashEvidence.javaStack(o.getString("stack")), ReportPrefs.maskNames(ctx)), stack = f,
                logName = o.optString("logName"), fromHistory = false)
        }
    }

    internal fun category(reason: Int, description: String? = null): String = when (reason) {
        ApplicationExitInfo.REASON_LOW_MEMORY -> "memory"
        ApplicationExitInfo.REASON_EXIT_SELF -> "self"
        else -> endedOf(reason, description).let { if (it == "gone") "unknown" else it }
    }

    /**
     * A session's ending (ReportJson.ENDED) from Android's reason its process ended. MIUI and HyperOS give a swipe out of the
     * recent apps as REASON_OTHER with [description] "SwipeUpClean". ColorOS's "o-stop(40)" isn't told apart: it is a swipe on
     * some devices and the system stopping the app on others, so it stays "gone" and the report says it ([exitDetail]).
     */
    internal fun endedOf(reason: Int, description: String? = null): String = when (reason) {
        ApplicationExitInfo.REASON_OTHER -> when {
            SWIPED.matches(description?.trim().orEmpty()) -> "closed"
            // Android clearing out processes with nothing in front (crash capture audit 2026-12-09).
            CLEARED.containsMatchIn(description.orEmpty()) -> "killed"
            else -> "gone"
        }
        ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE -> "crash"
        ApplicationExitInfo.REASON_ANR -> "anr"
        ApplicationExitInfo.REASON_LOW_MEMORY, ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE, ApplicationExitInfo.REASON_PERMISSION_CHANGE,
        ApplicationExitInfo.REASON_DEPENDENCY_DIED, 14 /* REASON_FREEZER, Android 14 */ -> "killed"
        ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_USER_STOPPED,
        16 /* REASON_PACKAGE_UPDATED: an update installed over the running app */ -> "closed"
        ApplicationExitInfo.REASON_SIGNALED, ApplicationExitInfo.REASON_EXIT_SELF -> "signal"
        else -> "gone"
    }

    private val CLEARED = Regex("""\btoo many empty|\bempty for """)
    private val SWIPED = Regex("""(?:.* due to )?SwipeUpClean""")
    private const val DETAIL_MAX = 100
    private val DOTTED = Regex("""[A-Za-z_]\w*(?:\.\w+)+""")

    /**
     * "reason 13: [UNKNOWN] stop com.joeysretro.joey64 due to o-stop(40)": the reason and description of an end [endedOf]
     * can't place, on one short line. Paths, addresses, player names and other apps' names are taken out.
     */
    internal fun exitDetail(reason: Int, description: String?, app: String, names: List<String>): String {
        val line = description.orEmpty().lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty().take(500)
        val said = cleanText(line, names).replace(Regex("""\S*[/\\@]\S*""")) { if (it.value == "<path>") it.value else "<removed>" }
            .replace(DOTTED) { if (it.value == app) it.value else "<removed>" }
            .filter { it >= ' ' }.take(DETAIL_MAX)
        return if (said.isEmpty()) "reason $reason" else "reason $reason: $said"
    }

    /** Lines of a log excerpt: the last ones, and before them the room's own lines from earlier in the process. */
    private const val LOG_TAIL = 400
    private const val LOG_NET = 150
    /** Earlier dip lines kept (slow frames, with their stats and clocks lines: 20 dips' worth). */
    private const val LOG_DIPS = 80
    /** The most the earlier lines take of the excerpt's [ReportJson.MAX_RAW_LOG] characters; the tail gets the rest. */
    private const val HEAD_MAX = 12_000

    /**
     * The excerpt of process [pid]'s session log (LogFiles' "-<pid>-app.log") for a problem or netplay session: its last
     * [LOG_TAIL] lines, after up to [LOG_NET] earlier netplay lines and [LOG_DIPS] earlier dip lines. Paths, public addresses and the room's player names
     * ([names]) are taken out; null when the log is gone.
     */
    private fun logExcerpt(ctx: Context, pid: Int, names: List<String>, logName: String, until: String? = null): String? {
        val f = CrashEvidence.logFile(com.joeysretro.joey64.LogFiles.dir(ctx), pid, logName) ?: return null
        return try { f.useLines { excerpt(recentLines(it, until), names) } } catch (_: java.io.IOException) { null }
    }

    /** Bound memory while preparing excerpts, including when delivery is throttled. Never keep a
     * partial path from a truncated line. The full log is streamed independently by SessionLogs. */
    internal fun recentLines(lines: Sequence<String>, until: String?): List<String> {
        val recent = ArrayDeque<String>()
        var size = 0
        for (line in lines) {
            if (until != null && line.length >= 14 && TIME.matches(line.substring(0, 14)) &&
                line.substring(0, 14) > until) break
            val safe = if (line.length <= 65536) line else "[oversize line]"
            recent.addLast(safe)
            size += safe.length + 1
            while (size > 2 * 1024 * 1024 || recent.size > 16000) size -= recent.removeFirst().length + 1
        }
        return recent
    }

    /**
     * The lines up to [until] ("MM-dd HH:mm:ss", as the log's lines start): a failed start's process is the library's, which
     * goes on logging after it (StartFailRecords). Lines without a time stay with the line before them.
     */
    internal fun until(lines: List<String>, until: String?): List<String> {
        if (until == null) return lines
        val end = lines.indexOfFirst { it.length >= 14 && TIME.matches(it.substring(0, 14)) && it.substring(0, 14) > until }
        return if (end < 0) lines else lines.subList(0, end)
    }
    private val TIME = Regex("""\d\d-\d\d \d\d:\d\d:\d\d""")

    /** [logExcerpt] without the file: pure, unit tested. */
    internal fun excerpt(lines: List<String>, names: List<String>): String {
        val tailFrom = maxOf(0, lines.size - LOG_TAIL)
        val early = lines.subList(0, tailFrom)
        // Before the tail: the room's lines, and each earlier dip (its "slow frames:" line with the stats line before it
        // and the clocks line after it: where the time went, and the clocks then), with its "longest freeze:" line, which
        // comes a few lines later.
        val keep = sortedSetOf<Int>()
        early.indices.filter { early[it].contains("netplay", true) || early[it].contains("playtogether", true) }.takeLast(LOG_NET).forEach { keep += it }
        val dips = sortedSetOf<Int>()
        for (i in early.indices) if (early[i].contains("slow frames:")) {
            dips += i
            ((i - 1) downTo maxOf(0, i - 4)).firstOrNull { early[it].contains("stats:") }?.let { dips += it }
            if (i + 1 < early.size && early[i + 1].contains("clocks:")) dips += i + 1
        } else if (early[i].contains("longest freeze:")) dips += i
        dips.toList().takeLast(LOG_DIPS).forEach { keep += it }
        val head = clean(keep.map { early[it] }.joinToString("\n"), names).let { h ->
            if (h.length <= HEAD_MAX) h else h.substring(h.indexOf('\n', h.length - HEAD_MAX).let { if (it < 0) h.length - HEAD_MAX else it + 1 })
        }
        // The tail gets what the head leaves; cut at a line start, so the earlier lines are never the part that's lost.
        val room = ReportJson.MAX_RAW_LOG - (if (head.isEmpty()) 0 else head.length + 5)
        val tail = clean(lines.subList(tailFrom, lines.size).joinToString("\n"), names).let { t ->
            if (t.length <= room) t else t.substring(t.indexOf('\n', t.length - room).let { if (it < 0) t.length - room else it + 1 })
        }
        return ReportJson.logText(if (head.isEmpty()) tail else "$head\n...\n$tail")
    }

    private fun clean(s: String, names: List<String>): String = cleanText(s, names)

    /** Names (whole ones only), paths and public addresses out of a part of an excerpt or a whole log (SessionLogs). */
    internal fun cleanText(s: String, names: List<String>): String {
        var text = s
        // Whole names only (review 2026-11-15: a plain replace turned part of a longer word, the app's name too, into "<player>"), in any
        // case (a RetroAchievements display name can differ from the sign-in name's case).
        for (n in names.map { it.trim() }.filter { it.length >= 2 }.distinct().sortedByDescending { it.length })
            text = text.replace(Regex("(?<![\\p{L}\\p{N}_])" + Regex.escape(n) + "(?![\\p{L}\\p{N}_])", RegexOption.IGNORE_CASE), "<player>")
        return com.joeysretro.joey64.LogMask.addresses(scrub(text))
    }

    @androidx.annotation.RequiresApi(30)
    private fun historyExits(ctx: Context, once: Boolean, seen: CrashEvidence.Seen, stacks: List<Pair<File, org.json.JSONObject>>,
                             receipts: List<Pair<File, org.json.JSONObject>>, used: MutableSet<File>, now: Long): List<Exit> {
        val history = try {
            ctx.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 64)
        } catch (_: Exception) { emptyList() }
        return history.filter { it.processName == ctx.packageName }.map { x ->
            val kind = when (x.reason) {
                ApplicationExitInfo.REASON_CRASH -> "java"
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "native"
                ApplicationExitInfo.REASON_ANR -> "anr"
                else -> null
            }
            val frames = org.json.JSONArray()
            val stack = if (kind != "java") null else stacks.singleOrNull { (_, o) ->
                o.optString("process", ctx.packageName) == x.processName && CrashEvidence.near(o, x.pid, x.timestamp) &&
                    history.count { it.reason == x.reason && it.processName == x.processName &&
                        CrashEvidence.near(o, it.pid, it.timestamp) } == 1
            }
            stack?.let { used += it.first }
            val detail = if (!once && seen.fresh(x.pid, x.timestamp, kind) && x.timestamp <= now)
                summary(ctx, x, stack?.second?.optString("stack"), frames) else ""
            val alreadyCaptured = kind == "java" && stack == null && receipts.any { CrashEvidence.near(it.second, x.pid, x.timestamp) }
            val ended = endedOf(x.reason, x.description)
            Exit(x.pid, x.processName, x.timestamp, ended, category(x.reason, x.description),
                if (alreadyCaptured) null else kind, x.status, detail, frames, stack?.first, stack?.second?.optString("logName"),
                detail = if (ended == "gone") exitDetail(x.reason, x.description, ctx.packageName, ReportPrefs.maskNames(ctx)) else null)
        }
    }

    @androidx.annotation.RequiresApi(30)
    private fun summary(ctx: Context, x: ApplicationExitInfo, stack: String?, frames: org.json.JSONArray): String {
        val head = when (x.reason) {
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash, signal ${x.status}"
            ApplicationExitInfo.REASON_ANR -> "not responding (ANR)"
            else -> "crash (Java)"
        }
        val detail = when (x.reason) {
            ApplicationExitInfo.REASON_ANR -> try {
                x.traceInputStream?.use { input ->
                    CrashEvidence.anrStack(input.readNBytesCompat(128 * 1024).toString(Charsets.UTF_8), x.pid, x.processName)
                }
            } catch (_: Exception) { null }
            // A Java crash has no trace in the exit record: LogFiles kept the stack when it happened.
            ApplicationExitInfo.REASON_CRASH -> stack?.let { CrashEvidence.javaStack(it) }
            // A native crash's tombstone (Android 12+): the signal and the crashing thread's backtrace.
            ApplicationExitInfo.REASON_CRASH_NATIVE -> try {
                x.traceInputStream?.use { s -> s.readNBytesCompat(8 shl 20) }?.let { Tombstone.summary(it, frames) }
            } catch (e: Exception) { null }
            else -> null
        }
        // A native crash's tombstone starts with the signal itself: "native crash" is enough above it.
        val top = if (x.reason == ApplicationExitInfo.REASON_CRASH_NATIVE && detail != null)
            "native crash" else head
        return cleanText(top + (detail?.let { "\n" + it } ?: ""), ReportPrefs.maskNames(ctx))
    }

    /**
     * When a crash happened, in UTC to the second, on the summary's first line: a report's crashes couldn't be placed
     * (report 67: six out-of-memory crashes on the Duo after 0.2.5, 11-18). The server keeps the summary as it is, so
     * the time needed no server change.
     */
    internal fun crashTime(ms: Long): String =
        java.text.SimpleDateFormat("'at' yyyy-MM-dd HH:mm:ss 'UTC'", java.util.Locale.US)
            .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date(ms))

    /** At most [max] bytes of the stream (InputStream.readNBytes is Android 13+). */
    private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (out.size() < max) {
            val n = read(buf, 0, minOf(buf.size, max - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    /**
     * Paths and content addresses out of crash text (a file name in an exception's message can name the user's folders).
     * A path runs to the end of its line, a quote or ": " (folder names have spaces: "/storage/.../John Smith/Zelda.z64"
     * left " Smith/Zelda.z64" behind), and SAF document ids ("primary:ROMs/...", an SD card's "1A2B-3C4D:...") go too
     * (code audit 3, p7 L3). Content URIs have no spaces (they're percent-encoded).
     */
    fun scrub(s: String): String = s
        .replace(Regex("""content://\S+"""), "<path>")
        .replace(Regex("""file://$PATH_REST"""), "<path>")
        .replace(Regex("""/(storage|sdcard|mnt|data|home|Users)/$PATH_REST"""), "<path>")
        .replace(Regex("""\b(primary|[0-9A-F]{4}-[0-9A-F]{4}):[^\s"']$PATH_REST"""), "<path>")

    /** The rest of a path: up to the end of its line, a quote or ": ". */
    private const val PATH_REST = """(?:(?!: )[^\n"'])*"""

    /**
     * Sessions left in open/ by a process that is gone: they didn't end with a quit. Each is sent ended as Android
     * recorded its process's end ([endedOf]: crash, anr, killed, closed, signal; gone with no record), and a crash's
     * event gets the game's MD5.
     */
    private fun sweepOpen(ctx: Context, exits: List<Exit>, once: Boolean, seen: CrashEvidence.Seen) {
        val alive = try {
            ctx.getSystemService(ActivityManager::class.java).runningAppProcesses.orEmpty().map { it.pid }.toSet()
        } catch (_: Exception) { emptySet() }
        val now = System.currentTimeMillis()
        val self = android.os.Process.myPid()
        val current = com.joeysretro.joey64.LogFiles.session
        val pending = ReportFiles.pending(ctx)
        val open = CrashEvidence.pending(ReportFiles.open(ctx))
        val since = ReportPrefs.exitsAfter(ctx)
        val claims = mutableMapOf<Exit, JSONObject>()
        val resolved = mutableListOf<Pair<File, JSONObject>>()
        for ((f, o) in open) {
            if (once && !o.optBoolean("onceOnly")) continue
            val pid = o.optInt("pid", f.nameWithoutExtension.substringBefore('-').toIntOrNull() ?: -1)
            if (pid == self && (o.optString("logName").isEmpty() || o.optString("logName") == current)) continue
            if (pid != self && pid in alive) continue
            if (!o.optBoolean("finished")) {
                // A later session in a reused PID bounds the earlier one's lifetime.
                val next = open.map { it.second }.filter { it.optInt("pid") == pid && it.optLong("startedAt") > o.optLong("startedAt") }
                    .minOfOrNull { it.optLong("startedAt") } ?: (now + 1)
                val duplicate = open.count { it.second.optInt("pid") == pid &&
                    it.second.optLong("startedAt") == o.optLong("startedAt") } > 1
                val x = if (duplicate) null else CrashEvidence.match(o, exits, minOf(now, next - 1))
                CrashEvidence.resolve(o, x)
                sweptLive(o)
                if (x?.kind != null) claims[x] = o
            }
            resolved += f to o
        }
        if (!once && ReportPrefs.on(ctx)) {
            val install = ReportPrefs.install(ctx)
            val found = exits.filter { seen.fresh(it.pid, it.at, it.kind) && it.at <= now }
            for (x in found) {
                val id = CrashEvidence.eventId(install, x)
                CrashEvidence.stage(File(ReportFiles.dir(ctx), "crashes"), CrashEvidence.crash(id, x, claims[x]))
                if (!x.fromHistory) ReportFiles.write(File(ReportFiles.dir(ctx), "java-seen/$id.json"),
                    JSONObject().put("pid", x.pid).put("at", x.at).toString())
            }
            // Advance only after every crash has its own durable copy. Delivery no longer depends on this cursor.
            val floor = seen.mark(found)
            if (floor > since) ReportPrefs.setExitsAfter(ctx, floor)
            for (x in exits) if (x.at <= now && !seen.fresh(x.pid, x.at, x.kind)) x.stack?.delete()
        }
        for ((f, o) in resolved) {
            if (!ReportPrefs.on(ctx) && !ReportPrefs.once(ctx)) return
            if (!o.has("eventId")) o.put("eventId", java.util.UUID.randomUUID().toString().replace("-", ""))
            ReportFiles.write(File(pending, o.getString("eventId") + ".json"), o.toString())
            f.delete()
        }
    }

    /**
     * How a session left open by a dead process ended: a crash or ANR as Android recorded it; else what the play's last
     * open write said (the GPU lost, the core stuck in a frame past [SessionTracker.STUCK_MS], the game frozen: crash
     * capture audit 2026-12-09, gaps 1, 5, 6), so a swipe or kill after them isn't a plain close; else Android's reason
     * ([endedOf]), gone with no record. Pure: unit tested.
     */
    internal fun sweptEnded(android: String, stuckMs: Long, frozen: Boolean, gpuLost: Boolean): String = when {
        android == "crash" || android == "anr" -> android
        gpuLost -> "gpu"
        stuckMs > SessionTracker.STUCK_MS -> "stuck"
        frozen -> "frozen"
        else -> android
    }

    /** [sweptEnded] for a session [CrashEvidence.resolve] has just given Android's ending; its live fields come out. */
    internal fun sweptLive(o: JSONObject) {
        val android = o.optString("ended")
        val ended = sweptEnded(android, o.optLong(SessionTracker.OPEN_STUCK_MS, 0), o.optBoolean(SessionTracker.OPEN_FROZEN),
            o.optBoolean(SessionTracker.OPEN_GPU_LOST))
        for (k in listOf(SessionTracker.OPEN_STUCK_MS, SessionTracker.OPEN_FROZEN, SessionTracker.OPEN_GPU_LOST)) o.remove(k)
        o.put("ended", ended)
    }

    /** Without an exit time the last lifecycle event is still known. Never count time until the next launch as play in the background. */
    internal fun recordEnd(o: JSONObject, ended: String?, timestamp: Long?, detail: String? = null) {
        val bgSince = o.optLong("bgSince", 0)
        o.remove("bgSince")
        o.put("ended", ended ?: "gone")
        if (bgSince > 0 && timestamp != null && timestamp >= bgSince) o.put("bgSeconds", (timestamp - bgSince) / 1000)
        if (ended == null || ended == "gone") {
            o.put("exitMatched", ended != null)
            o.put("lastBackground", bgSince > 0)
            if (detail != null) o.put("exitDetail", detail)
        }
    }

    /** Before the first answer only a sanitized stack is kept locally. No report ID or upload until Yes. */
    fun keepJavaCrash(ctx: Context, stack: String) {
        try {
            if (!ReportPrefs.on(ctx) && ReportPrefs.asked(ctx)) return
            val log = com.joeysretro.joey64.LogFiles.session
            val record = JSONObject().put("at", System.currentTimeMillis()).put("pid", android.os.Process.myPid())
                .put("process", ctx.packageName).put("logName", log)
                .put("stack", cleanText(CrashEvidence.javaStack(stack.take(16384)), ReportPrefs.maskNames(ctx)))
            ReportFiles.write(File(ReportFiles.dir(ctx), "java/$log.json"), record.toString())
            if (!ReportPrefs.asked(ctx)) CrashPosts.trim(File(ReportFiles.dir(ctx), "java"))
        } catch (_: Exception) { }
    }

    /**
     * The main screen as layouts see it: its size in pixels, long side first, and its density in dpi
     * (the Thor's main screen, not the second one). Null when Android won't say.
     */
    @Suppress("DEPRECATION")
    private fun mainScreen(ctx: Context): Triple<Int, Int, Int>? = try {
        val dm = ctx.getSystemService(android.hardware.display.DisplayManager::class.java)
        val display = dm.getDisplay(android.view.Display.DEFAULT_DISPLAY)
        val m = android.util.DisplayMetrics().also { display.getRealMetrics(it) }
        Triple(maxOf(m.widthPixels, m.heightPixels), minOf(m.widthPixels, m.heightPixels), m.densityDpi)
    } catch (e: RuntimeException) { null }
}
