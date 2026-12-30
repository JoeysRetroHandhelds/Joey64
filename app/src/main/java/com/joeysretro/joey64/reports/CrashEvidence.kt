package com.joeysretro.joey64.reports

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** PID, process, log name and wall times are local lookup keys. */
internal object CrashEvidence {
    data class Exit(val pid: Int, val process: String, val at: Long, val ended: String, val category: String,
                    val kind: String? = null, val status: Int? = null, val summary: String = "",
                    val frames: JSONArray? = null, val stack: File? = null, val logName: String? = null,
                    val fromHistory: Boolean = true,
                    /** What Android wrote about an end no reason covers ([ReportSender.exitDetail]); null for the others. */
                    val detail: String? = null)

    internal fun matchesSession(pid: Int, name: String): Boolean {
        if (pid <= 0 || name.length < 17 || name[8] != '-' || name[15] != '-') return false
        val suffix = pid.toString()
        if (name.length != 16 + suffix.length || !name.endsWith(suffix)) return false
        for (i in 0 until 15) if (i != 8 && name[i] !in '0'..'9') return false
        return true
    }

    fun logFile(dir: File, pid: Int, name: String, suffix: String = "app"): File? {
        if (!matchesSession(pid, name)) return null
        return File(dir, "$name-$suffix.log").takeIf { it.isFile }
    }

    /** A PID can be reused. Only a single exit within a known process lifetime is attributable. */
    fun match(o: JSONObject, exits: List<Exit>, until: Long): Exit? {
        val pid = o.optInt("pid")
        val process = o.optString("process")
        val from = o.optLong("startedAt")
        val last = o.optLong("observedAt", from)
        if (pid <= 0 || process.isBlank() || from <= 0 || last < from || last > until) return null
        return exits.singleOrNull { it.pid == pid && it.process == process && it.at in last..until &&
            (it.logName == null || it.logName == o.optString("logName")) }
    }

    fun resolve(o: JSONObject, exit: Exit?) {
        ReportSender.recordEnd(o, exit?.ended, exit?.at, exit?.detail)
        val d = o.optJSONObject("diagnostics") ?: JSONObject().also { o.put("diagnostics", it) }
        d.put("exit", exit?.category ?: "unknown")
        d.put("exitMatched", exit?.fromHistory == true)
        exit?.status?.takeIf { it in 0..255 }?.let { d.put("status", it) }
        exit?.kind?.let { d.put("kind", it) }
    }

    // Exception messages and thread names can contain document names, ROM paths, URIs or user input.
    // Keep class names and method locations only, including for the pre-0017 plaintext files.
    fun javaStack(text: String): String {
        val frame = Regex("""at [\w.$<>-]+\((?:[\w.$-]+\.(?:java|kt)(?::\d+)?|Native Method|(?:Unknown Source|SourceFile)(?::\d+)?)\)""")
        val type = Regex("""(?:Caused by: |Suppressed: )?(?:[\w$]+\.)+[\w$]+(?::|$)""")
        return text.lineSequence().map { it.trim() }.mapNotNull { line ->
            when {
                frame.matches(line) -> line
                else -> type.find(line)?.takeIf { it.range.first == 0 }?.value?.removeSuffix(":")
            }
        }.take(48).joinToString("\n").take(1850)
    }

    // ANR reports can include command lines, custom thread names, and unrelated process
    // dumps. Keep only method locations from the matching main thread, never dump headers.
    fun anrStack(text: String, pid: Int, process: String): String? {
        val header = Regex("""----- pid (\d+)(?: .*)?""")
        val sections = text.lineSequence().map { it.trim() }.toList()
        var target = sections.none { it.startsWith("----- pid ") }
        var main = false
        val frames = mutableListOf<String>()
        for (line in sections) {
            if (line.startsWith("-----")) {
                if (main) break
                target = header.matchEntire(line)?.groupValues?.get(1)?.toIntOrNull() == pid
            } else if (line.startsWith("Cmd line:")) {
                if (main) break
                target = target && line.substringAfter(':').trim() == process
            } else if (line.startsWith('"')) {
                if (main) break
                main = target && line.startsWith("\"main\" ")
            } else if (main && line.startsWith("at ") && line.length <= 512) {
                frames.add(line)
                if (frames.size == 48) break
            }
        }
        return javaStack(frames.joinToString("\n")).ifBlank { null }
    }

    fun stacks(root: File, since: Long): List<Pair<File, JSONObject>> {
        val old = Regex("""java-crash-(\d+)\.txt""")
        val legacy = root.listFiles().orEmpty().mapNotNull { f ->
            val pid = old.matchEntire(f.name)?.groupValues?.get(1)?.toIntOrNull() ?: return@mapNotNull null
            if (f.lastModified() <= since) return@mapNotNull null
            f to JSONObject().put("pid", pid).put("at", f.lastModified()).put("stack", javaStack(f.readText()))
        }
        return legacy + pending(File(root, "java")).filter { it.second.optLong("at") > since }
    }

    fun near(o: JSONObject, pid: Int, at: Long) = o.optInt("pid") == pid && at - o.optLong("at") in 0L..60_000L

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
    fun driverHash(file: File): String? = try {
        val digest = MessageDigest.getInstance("MD5")
        file.inputStream().use { input ->
            val buf = ByteArray(65536)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        hex(digest.digest())
    } catch (_: java.io.IOException) { null }

    // Only the main process is queried. Keys never leave this install. Keep a window wider
    // than Android's 64 rows so a late older crash can be collected without reparsing old traces.
    fun key(pid: Int, at: Long, kind: String?) = "$pid:$at:$kind"

    class Seen(private val file: File, private val floor: Long) {
        private val rows = if (file.exists()) JSONObject(file.readText()) else JSONObject()
        fun fresh(pid: Int, at: Long, kind: String?) =
            kind != null && at > floor && !rows.has(key(pid, at, kind))

        fun mark(found: List<Exit>): Long {
            if (found.isEmpty()) return floor
            for (x in found) rows.put(key(x.pid, x.at, x.kind), x.at)
            val times = rows.keys().asSequence().map { rows.getLong(it) }.sortedDescending().toList()
            val next = maxOf(floor, times.getOrNull(128) ?: floor)
            // Keep the evicted keys until the next successful sweep commits the new floor.
            rows.keys().asSequence().filter { rows.getLong(it) <= floor }.toList().forEach { rows.remove(it) }
            ReportFiles.write(file, rows.toString())
            return next
        }
    }

    fun eventId(install: String, x: Exit): String {
        val key = listOf(install, x.process, x.pid, x.at, x.kind).joinToString("|")
        return hex(MessageDigest.getInstance("SHA-256").digest(key.toByteArray())).take(32)
    }

    fun crash(id: String, x: Exit, session: JSONObject?): JSONObject {
        val d = session?.optJSONObject("diagnostics")?.let { JSONObject(it.toString()) } ?: JSONObject()
        d.put("exit", x.category).put("kind", x.kind)
        x.frames?.takeIf { it.length() > 0 }?.let { d.put("frames", it) }
        val side = when { x.kind == "native" -> "core"; session != null -> "host"; else -> "launcher" }
        return ReportJson.crash(session?.optString("md5"), side, x.summary).apply {
            put("eventId", id)
            ReportJson.md5(session?.optString("eventId"))?.let { put("sessionId", it) }
            put("diagnostics", d)
        }
    }

    /** Atomic, idempotent staging. Retries need no access to Android's original tombstone. */
    fun stage(dir: File, event: JSONObject): File {
        val file = File(dir, event.getString("eventId") + ".json")
        if (!file.exists()) ReportFiles.write(file, event.toString())
        return file
    }

    /** Persist the key on upgrade before making a request that may lose its response. */
    fun identify(file: File, event: JSONObject) {
        if (ReportJson.md5(event.optString("eventId")) != null) return
        event.put("eventId", SessionLogs.newId())
        ReportFiles.write(file, event.toString())
    }

    fun pending(dir: File): List<Pair<File, JSONObject>> =
        dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty().sortedBy { it.lastModified() }
            .mapNotNull { f -> try { f to JSONObject(f.readText()) } catch (_: Exception) { null } }

    fun acknowledge(batch: List<Pair<File, JSONObject>>, accepted: Int, code: Int) {
        if (code == 204) batch.take(accepted).forEach { it.first.delete() }
    }
}
