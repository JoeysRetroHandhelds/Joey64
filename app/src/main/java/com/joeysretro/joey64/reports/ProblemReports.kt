package com.joeysretro.joey64.reports

import android.content.Context
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.LogFiles
import com.joeysretro.joey64.launcher.update.AppUpdates
import com.joeysretro.joey64.staterequest.StateUpload
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.io.Writer
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPOutputStream

/**
 * The pause menu's Report a problem: what the player picked, the game, this device, the settings that differ from the
 * defaults, the paused game's picture (unless turned off) and this play's log, to the reports server's POST /v1/problem
 * (server/reports/src/problem.js). Apart from Send reports: it goes because the player sent it, and changes nothing there.
 * Each one is a folder in `files/problems/` (item.json, picture, log.gz) until the server has it: sent at once, else when
 * the library is open ([sendWaiting]); [MAX_WAITING] at most, [KEEP_DAYS] days at most.
 */
object ProblemReports {
    /**
     * Report a problem in the pause menu, its answers and what waits to be sent. Off until the reports server takes
     * POST /v1/problem (server/reports, migrations/0022-problems.sql): nothing names it, nothing is kept and nothing is sent.
     */
    const val OFFERED = false

    /** The pause menu's row: a play that can save, of a game known by its MD5. */
    fun canReport(saves: Boolean, md5: String?): Boolean = OFFERED && saves && ReportJson.md5(md5) != null

    private const val TAG = "Joey64Problem"
    enum class What(val key: String) { Picture("picture"), Sound("sound"), Slow("slow"), Frozen("frozen"), Controls("controls"), Other("other") }
    /** [Offline]: no answer at all; [Later]: the server is busy or full; both are tried again. [Refused]: never taken. */
    enum class Outcome { Sent, Offline, Later, Refused }

    internal const val MAX_WAITING = 5
    internal const val KEEP_DAYS = 30
    /** The try whose wait is the longest (17 hours): every later one waits as long. */
    private const val LONGEST_WAIT = 10
    /** The server's limits (problem.js). */
    const val MAX_PICTURE = 1 shl 20
    internal const val MAX_LOG = 1 shl 20
    /** The most of a play's log, raw: the next is taken when the one before packs to more than [MAX_LOG]. */
    private val RAW = longArrayOf(16L shl 20, 4L shl 20, 1L shl 20)

    private fun dir(ctx: Context) = File(ctx.filesDir, "problems")

    /** What the server takes, checked there again (validate.js problem). Null without the game's MD5. */
    fun facts(what: What, app: String, core: String?, d: ReportJson.Device, md5: String?, header: String?, title: String?,
              renderer: String?, scale: Number, driverId: String?, settings: JSONObject): JSONObject? {
        val m = ReportJson.md5(md5) ?: return null
        return JSONObject().apply {
            put("format", 1)
            put("id", SessionLogs.newId())
            put("what", what.key)
            put("app", ReportJson.clean(app, 32) ?: "?")
            ReportJson.clean(core, 64)?.let { put("core", it) }
            put("device", JSONObject().apply {
                ReportJson.clean(d.maker, 64)?.let { put("maker", it) }
                ReportJson.clean(d.model, 64)?.let { put("model", it) }
                ReportJson.clean(d.soc, 64)?.let { put("soc", it) }
                ReportJson.clean(d.gpu, 64)?.let { put("gpu", it) }
                ReportJson.clean(d.driver, 96)?.let { put("driver", it) }
                if (d.android in 21..99) put("android", d.android)
                ReportJson.clean(d.board, 64)?.let { put("board", it) }
                ReportJson.clean(d.hardware, 64)?.let { put("hardware", it) }
            })
            put("md5", m)
            ReportJson.header(header)?.let { put("header", it) }
            ReportJson.clean(title, 200)?.let { put("title", it) }
            ReportJson.clean(renderer, 16)?.let { put("renderer", it) }
            scale.toDouble().takeIf { it in 1.0..16.0 && it * 2 % 1.0 == 0.0 }?.let { put("scale", if (it % 1.0 == 0.0) it.toInt() else it) }
            driverId?.takeIf { Regex("[a-z0-9]{1,16}").matches(it) }?.let { put("driverId", it) }
            put("settings", ReportJson.settings(settings))
        }
    }

    /** Keeps one until the server has it. [keep]: this game's names in the log; [hide]: every other game's. Null when it can't be kept. */
    fun queue(ctx: Context, facts: JSONObject, picture: ByteArray?, play: LogFiles.Play?, keep: List<String>, hide: List<String>): File? {
        val box = dir(ctx).apply { mkdirs() }
        val item = File(box, "${System.currentTimeMillis()}-${facts.getString("id")}")
        val part = File(box, item.name + ".part")
        return try {
            part.mkdirs()
            picture?.takeIf { it.size <= MAX_PICTURE }?.let { File(part, "picture").writeBytes(it) }
            play?.let { writeLog(it, File(part, "log.gz"), ReportPrefs.maskNames(ctx), GameNames(keep, hide + ownFiles(File(ctx.filesDir, "video")))) }
            File(part, "item.json").writeText(JSONObject().put("facts", facts).put("tries", 0).put("next", 0L).toString())
            if (!part.renameTo(item)) throw IOException("can't keep ${item.name}")
            tidy(box)
            item
        } catch (e: IOException) {
            JLog.w(TAG, "problem: not kept ($e)"); part.deleteRecursively(); null
        }
    }

    /** A line without the player's own shader, preset or overlay where the log says it as a setting's value: short names too. */
    internal fun ownValues(line: String): String {
        if (':' !in line) return line
        var s = line
        if ("slang:" in s || "raov:" in s) s = s.replace(OWN_FILE, "$1:own")
        if ("preset:" in s || "match:" in s) s = s.replace(OWN_NAME, "$1:own")
        if ("RetroArch overlay " in s) s = s.replace(OWN_OVERLAY, "$1own: own$2")
        return s
    }
    private val OWN_FILE = Regex("""\b(slang|raov):(?!${com.joeysretro.joey64.video.SlangPack.FOLDER})(?:.*(?i:\.slangp|\.cfg)|.*$)""")
    private val OWN_NAME = Regex("""\b(preset|match):\S.*$""")
    private val OWN_OVERLAY = Regex("""(RetroArch overlay ).*(, game at )""")

    /** The player's own shaders, overlays, pictures and presets, by file and folder name: the log says them when one is on. */
    internal fun ownFiles(video: File): List<String> = listOf("slang", "overlays", "images", "presets").flatMap { d ->
        val root = File(video, d)
        root.walkTopDown().onEnter { it == root || !it.name.startsWith(com.joeysretro.joey64.video.SlangPack.FOLDER) }.filter { it != root }.take(20_000)
            .filter { it.isDirectory || it.extension.lowercase() in NAMED }.map { if (it.isDirectory) it.name else it.name.substringBeforeLast('.') }.toList()
    }.distinct().filterNot { it.lowercase() in LOG_WORDS }
    private val NAMED = setOf("slangp", "cfg", "json", "png", "jpg", "jpeg", "webp")
    /** The log's own words, whatever a file is called. */
    private val LOG_WORDS = setOf("shader", "shaders", "overlay", "overlays", "preset", "presets", "image", "images", "frame", "border", "borders", "picture", "index", "video", "retroarch", "joey64")

    /** The oldest past [MAX_WAITING], those kept too long, and what a process that ended left half made. */
    internal fun tidy(box: File, now: Long = System.currentTimeMillis()) {
        val all = box.listFiles().orEmpty().filter { it.isDirectory }
        fun at(f: File) = f.name.substringBefore('-').toLongOrNull() ?: 0L
        all.filter { it.name.endsWith(".part") && now - at(it) > 3_600_000L }.forEach { it.deleteRecursively() }
        all.filterNot { it.name.endsWith(".part") }.sortedByDescending { at(it) }
            .forEachIndexed { i, f -> if (i >= MAX_WAITING || now - at(f) > KEEP_DAYS * 86_400_000L) f.deleteRecursively() }
    }

    /** This play's log: the header, then the app's lines and the system's since the play's start, cleaned as a report's are. */
    internal fun writeLog(play: LogFiles.Play, out: File, names: List<String>, games: GameNames) {
        com.joeysretro.joey64.JLog.flush()
        for (max in RAW) {
            GZIPOutputStream(out.outputStream().buffered(), 64 * 1024).bufferedWriter().use { w ->
                lines(play.app, 0, play.headerEnd, w, names, games)
                lines(play.app, play.appFrom, play.app.length(), w, names, games, max)
                if (play.system.isFile) {
                    w.write("\n===== system log (this play) =====\n")
                    lines(play.system, play.systemFrom, play.system.length(), w, names, games, max / 4)
                }
            }
            if (out.length() <= MAX_LOG) return
        }
        out.delete()
    }

    /** [f]'s lines from byte [from] to [to]; more than [max]: the first quarter of it and the end, with a line saying so. */
    private fun lines(f: File, from: Long, to: Long, w: Writer, names: List<String>, games: GameNames, max: Long = Long.MAX_VALUE, cutStart: Boolean = false, cutEnd: Boolean = false) {
        if (to <= from || !f.isFile) return
        if (to - from > max) {
            lines(f, from, from + max / 4, w, names, games, cutEnd = true)
            w.write("\n... ${(to - from - max) shr 10} KB of the log left out here ...\n")
            lines(f, to - max * 3 / 4, to, w, names, games, cutStart = true)
            return
        }
        RandomAccessFile(f, "r").use { raf ->
            raf.seek(from)
            var left = to - from
            val input = object : java.io.InputStream() {
                override fun read(): Int = if (left <= 0) -1 else raf.read().also { if (it >= 0) left-- }
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    if (left <= 0) return -1
                    val n = raf.read(b, off, minOf(len.toLong(), left).toInt())
                    if (n > 0) left -= n
                    return n
                }
            }
            val block = StringBuilder()
            fun flush() { if (block.isNotEmpty()) { w.write(SessionLogs.cleanBlock(block.toString(), names)); block.setLength(0) } }
            // Whole lines only: the rest of one cut in two isn't known for what it is.
            var held: String? = null
            fun put(line: String) {
                block.append(games.clean(ownValues(line))).append('\n')
                if (block.length >= 256 * 1024) flush()
            }
            var first = cutStart
            input.bufferedReader().forEachLine { line ->
                if (first) { first = false; return@forEachLine }
                held?.let(::put); held = line
            }
            if (!cutEnd) held?.let(::put)
            flush()
        }
    }

    /**
     * Takes other games' names out of a line: [hide] go, [keep] (this game's) stay, the longest at a place winning (a hack's
     * file name often starts with this game's). Whole names only; ones under [SHORT] letters are left (they'd match words).
     */
    class GameNames(keep: List<String>, hide: List<String>) {
        private val byStart = HashMap<String, MutableList<Pair<String, Boolean>>>()
        init {
            val stay = keep.map { low(it.trim()) }.toSet()
            for (n in (stay + hide.map { low(it.trim()) }).filter { it.length >= SHORT }.sortedByDescending { it.length })
                byStart.getOrPut(n.substring(0, SHORT)) { ArrayList(1) }.add(n to (n in stay))
        }

        /** Letter by letter: a few change a text's length in lower case. */
        private fun low(s: String) = String(CharArray(s.length) { s[it].lowercaseChar() })

        fun clean(line: String): String {
            if (byStart.isEmpty() || line.length < SHORT) return line
            val low = low(line)
            var out: StringBuilder? = null
            var done = 0
            var i = 0
            while (i + SHORT <= low.length) {
                val hit = if (i > 0 && low[i - 1].isLetterOrDigit()) null else byStart[low.substring(i, i + SHORT)]
                    ?.firstOrNull { (n, _) -> low.startsWith(n, i) && (i + n.length == low.length || !low[i + n.length].isLetterOrDigit()) }
                if (hit == null) { i++; continue }
                if (!hit.second) {
                    val o = out ?: StringBuilder(line.length).also { out = it }
                    o.append(line, done, i).append("<another game>")
                    done = i + hit.first.length
                }
                i += hit.first.length
            }
            return out?.append(line, done, line.length)?.toString() ?: line
        }

        private companion object { const val SHORT = 5 }
    }

    /** Sends [item] now. It stays kept unless the server has it or will never take it. */
    fun send(ctx: Context, item: File): Outcome = send(item) { facts -> post(ctx, item, facts) } ?: Outcome.Later

    /** [dueOnly]: null before its next try (two sweeps at once both saw it due). [post]: the facts to the answer's code and Retry-After. */
    @Synchronized internal fun send(item: File, dueOnly: Boolean = false, post: (String) -> Pair<Int, Long?>): Outcome? {
        // Sent meanwhile by the other one.
        if (!item.isDirectory) return Outcome.Sent
        val file = File(item, "item.json")
        // One that can't be read now stays, until it's too old; one that isn't JSON never goes.
        val meta = try { JSONObject(file.readText()) } catch (e: IOException) { JLog.w(TAG, "problem: can't read ${item.name}"); return Outcome.Later }
            catch (e: org.json.JSONException) { item.deleteRecursively(); return Outcome.Refused }
        val tries = meta.optInt("tries")
        val now = System.currentTimeMillis()
        if (dueOnly && meta.optLong("next") > now) return null
        val (code, retryAfter) = post(meta.optJSONObject("facts")?.toString().orEmpty())
        // 409: an earlier try reached the server without its answer reaching us. No number of tries drops one: no connection, or a
        // server without this route yet (404), waits, and [KEEP_DAYS] ends it.
        val r = if (code == 409) StateUpload.Result.Sent else StateUpload.resultOf(code, retryAfter, minOf(tries, LONGEST_WAIT), now)
        JLog.i(TAG, "problem: HTTP $code, try ${tries + 1}")
        return when (r) {
            StateUpload.Result.Sent -> { item.deleteRecursively(); Outcome.Sent }
            is StateUpload.Result.Drop -> { item.deleteRecursively(); Outcome.Refused }
            is StateUpload.Result.Later -> {
                try { ReportFiles.write(file, meta.put("tries", tries + 1).put("next", r.at).toString()) }
                catch (e: IOException) { JLog.w(TAG, "problem: the next try isn't noted ($e)") }
                if (code == -1) Outcome.Offline else Outcome.Later
            }
        }
    }

    /** From the library: the ones still waiting that are due, oldest first, until one can't go now. */
    fun sendWaiting(ctx: Context) {
        if (!OFFERED) return
        val box = dir(ctx)
        if (!box.isDirectory) return
        tidy(box)
        for (item in box.listFiles().orEmpty().filter { it.isDirectory && !it.name.endsWith(".part") }.sortedBy { it.name }) {
            val r = try { send(item, dueOnly = true) { post(ctx, item, it) } } catch (e: Exception) { JLog.w(TAG, "problem: not sent ($e)"); return }
            when (r) { Outcome.Offline, Outcome.Later -> return; else -> {} }
        }
    }

    private const val BOUNDARY = "joey64-problem-5b0c27"

    private fun post(ctx: Context, item: File, facts: String): Pair<Int, Long?> {
        val c = URL(ReportSender.base(ctx) + "/v1/problem").openConnection() as HttpURLConnection
        return try {
            c.requestMethod = "POST"
            c.instanceFollowRedirects = false
            c.connectTimeout = 15_000; c.readTimeout = 60_000
            c.doOutput = true
            c.setChunkedStreamingMode(64 * 1024)
            c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$BOUNDARY")
            c.setRequestProperty("User-Agent", "Joey64/${AppUpdates.installedVersion(ctx)}")
            c.outputStream.buffered().use { out ->
                out.write("--$BOUNDARY\r\nContent-Disposition: form-data; name=\"facts\"\r\n\r\n$facts\r\n".toByteArray())
                for ((name, f) in listOf("picture" to File(item, "picture"), "log" to File(item, "log.gz"))) if (f.isFile) {
                    out.write(("--$BOUNDARY\r\nContent-Disposition: form-data; name=\"$name\"; filename=\"$name\"\r\n" +
                        "Content-Type: application/octet-stream\r\n\r\n").toByteArray())
                    f.inputStream().use { it.copyTo(out) }
                    out.write("\r\n".toByteArray())
                }
                out.write("--$BOUNDARY--\r\n".toByteArray())
            }
            c.responseCode to c.getHeaderField("Retry-After")?.trim()?.toLongOrNull()
        } catch (e: IOException) {
            -1 to null
        } finally { c.disconnect() }
    }
}
