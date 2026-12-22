package com.joeysretro.joey64.reports

import android.content.Context
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.library.FileKind
import com.joeysretro.joey64.launcher.library.LibraryScanner
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The library scan for reports (2026-11-30, after a player's Ocarina of Time never showed in the
 * library and no report could say why: a report only had played games). The scan's counts and the kinds of what it left
 * out: files that aren't ROM names (a .rar, a .gz), files read that aren't N64 ROMs (with what their bytes are), files that
 * couldn't be read. No file or folder names since 2026-12-01 ([nameless]). One record, replaced by each scan and kept only
 * when it differs from the last one sent; it rides with the next report like an import ([ImportRecords]), and Send now
 * sends it on its own. Server: migrations/0010-library.sql.
 */
object LibraryRecords {
    private const val TAG = "Joey64Reports"
    /** Names of each kind kept, at most. */
    const val MAX_NAMES = 30
    const val MAX_NAME = 120

    fun file(ctx: Context) = File(ReportFiles.dir(ctx), "library.json")
    private fun sentFile(ctx: Context) = File(ReportFiles.dir(ctx), "library-sent.txt")

    /**
     * [bios]: 64DD IPL dumps in the ROM folders (2026-12-09). They are in [notRoms] tagged as [FileKind.BIOS], so the
     * names still show them, but counted as BIOS files, not as not-ROMs.
     */
    fun record(r: LibraryScanner.Result, otherFiles: List<String>, otherDirs: List<String>, notRoms: List<String>, failed: List<String>,
               bios: Int = 0, time: ScanTime? = null): JSONObject =
        JSONObject().apply {
            put("type", "library")
            put("folders", r.folders); put("foldersSkipped", r.foldersSkipped); put("files", r.files); put("games", r.games)
            put("notRoms", notRoms.count { !FileKind.isBios(it) }); put("bios", bios)
            put("failed", failed.size); put("otherFiles", otherFiles.size)
            put("names", nameless(otherFiles, notRoms, failed))
            time?.let { putTime(it) }
        }

    /**
     * How the scan went (2026-12-07, after a Retroid Pocket 2S's
     * scan ran out of memory on 7z files and began again at every resume, and no report said so: a record was kept only
     * when a scan finished). [outcome] "done", "failed" (with [error]) or "running" (still reading after 2 minutes);
     * [done] of [total] files to read, [read] of them read as games, [readMs] spent reading, [sevenZ] 7z files found.
     * Server: migrations/0015.
     */
    data class ScanTime(val outcome: String, val read: Int, val done: Int, val total: Int, val readMs: Long, val sevenZ: Int,
                        val error: String? = null)

    /** A record for a scan that hasn't finished: its counts so far, no names. */
    fun partial(folders: Int, foldersSkipped: Int, files: Int, games: Int, notRoms: Int, failed: Int, time: ScanTime): JSONObject =
        JSONObject().apply {
            put("type", "library")
            put("folders", folders); put("foldersSkipped", foldersSkipped); put("files", files); put("games", games)
            put("notRoms", notRoms); put("failed", failed)
            put("names", nameless(emptyList(), emptyList(), emptyList()))
            putTime(time)
        }

    private fun JSONObject.putTime(t: ScanTime) {
        put("outcome", t.outcome); put("read", t.read); put("done", t.done); put("total", t.total); put("readMs", t.readMs)
        put("sevenZ", t.sevenZ); put("heapMb", Runtime.getRuntime().maxMemory() shr 20)
        t.error?.let { put("error", safeScanError(it)) }
    }

    /** Provider messages can contain unquoted names or paths with spaces. Keep only
     * structured diagnostics, including when sending records made by an older app. */
    fun errorText(e: Throwable): String {
        var c = e
        while (c.cause != null && c.cause !== c) c = c.cause!!
        return safeScanError(c.javaClass.simpleName + ": " + c.message.orEmpty())
    }

    internal fun safeScanError(raw: String): String {
        val type = raw.substringBefore(':')
        if (type !in SCAN_ERRORS) return "ScanError"
        val detail = raw.substringAfter(": ", "")
        if (type == "OutOfMemoryError") {
            ALLOCATION.find(detail)?.let { return "$type: ${it.value}" }
        }
        val code = ERRNO.find(detail)?.groupValues?.get(1) ?: detail
        return if (code in SCAN_CODES) "$type: $code" else type
    }

    private val SCAN_ERRORS = setOf("IOException", "FileNotFoundException", "SecurityException", "IllegalArgumentException",
        "IllegalStateException", "OutOfMemoryError", "EOFException", "ZipException", "ErrnoException", "AccessDeniedException",
        "RemoteException", "DeadObjectException", "FileSystemException", "SQLiteException", "SQLiteFullException",
        "SQLiteDiskIOException", "NullPointerException", "InterruptedException", "RuntimeException", "ScanError")
    private val ALLOCATION = Regex("""^Failed to allocate a [0-9]{1,19} byte allocation(?: with [0-9]{1,19} free bytes)?""")
    private val SCAN_CODES = setOf("ENOENT", "EACCES", "EPERM", "EIO", "ENOMEM", "ENOSPC",
        "EROFS", "EINVAL", "ENODEV", "EMFILE", "ENFILE", "EINTR", "EBADF", "ETIMEDOUT")

    /**
     * The tag a file that couldn't be read keeps in the record (2026-12-10, reports 1414, 768, 1253 and 1773: 13, 3, 5 and
     * 47 plain .z64 files failed with no reason given, and the Thor's and Pocket Micro's next scans read every one): the
     * innermost exception's class and, from an Android "open failed: ENOENT (...)" message, the errno name. Never the
     * message itself, which can hold the file's name.
     */
    fun readFailTag(e: Throwable): String {
        var c = e
        while (c.cause != null && c.cause !== c) c = c.cause!!
        val errno = ERRNO.find(c.message ?: "")?.groupValues?.get(1)
        return readTag(c.javaClass.simpleName, errno)
    }

    // A provider may put a filename where an errno would normally appear.
    private fun readTag(type: String, code: String?): String {
        val suffix = if (code in SCAN_CODES) " $code" else ""
        return "[read: $type$suffix] "
    }
    private val ERRNO = Regex("(?:failed|error): (E[A-Z0-9]{2,14})\\b")

    /**
     * What's left out, without names (2026-12-01, release audit: the names weren't on What's
     * sent): each file as its kind only, ".rar" or "[zip, 25.3 MB] .z64", counted ("x3"); subfolders not at all.
     */
    internal fun nameless(otherFiles: List<String>, notRoms: List<String>, failed: List<String>) = JSONObject().apply {
        put("other", kinds(otherFiles, tags = false)); put("dirs", JSONArray()); put("notRom", kinds(notRoms)); put("failed", kinds(failed))
    }

    /** "Zelda.rar" -> ".rar"; "[zip, 25.3 MB] Ocarina.z64" -> "[zip, 25.3 MB] .z64"; no extension -> "(none)". */
    internal fun kindOnly(s: String, tags: Boolean = true): String {
        val tag = TAG_RE.find(s)
        val name = if (tag != null) s.substring(tag.value.length) else s
        val dot = name.lastIndexOf('.')
        // A suffix can itself be a person's name or account number. Send only
        // recognized file kinds, including when retrying records from older builds.
        val ext = when {
            name == "(other)" -> "(other)"
            dot < 0 || dot == name.lastIndex -> "(none)"
            name.length - dot > 9 -> "(other)"
            else -> name.substring(dot).lowercase().takeIf { it in FILE_KINDS } ?: "(other)"
        }
        // Brackets can be part of a filename. ZIP exceptions can include entry names.
        // Only carry structured diagnostics, including when sanitizing older records again.
        val read = tag?.let { READ_TAG.matchEntire(it.value) }
        val prefix = when {
            !tags || tag == null -> ""
            FILE_TAG.matches(tag.value) -> tag.value
            read != null -> readTag(read.groupValues[1], read.groupValues[2])
            ZIP_TAG.matches(tag.value) -> tag.value
            tag.value.startsWith("[zip: ") -> "[zip: unreadable] "
            tag.value.startsWith("[read: ") -> "[read: unavailable] "
            else -> ""
        }
        return prefix + ext
    }
    private val FILE_KINDS = setOf(
        ".z64", ".n64", ".v64", ".ndd", ".d64", ".zip", ".7z", ".rar", ".gz", ".bz2", ".xz", ".zst", ".tar",
        ".rom", ".bin", ".u64", ".usa", ".jap", ".pal", ".eur", ".jpn", ".iso", ".chd", ".cue", ".m3u",
        ".ips", ".bps", ".ups", ".xdelta", ".xdelta3", ".vcdiff", ".patch", ".sav", ".eep", ".sra", ".fla",
        ".mpk", ".state", ".st", ".m64", ".srm", ".gb", ".gbc", ".gba", ".nes", ".sfc", ".smc", ".nds",
        ".txt", ".pdf", ".xml", ".json", ".ini", ".cfg", ".dat", ".log", ".md", ".nfo", ".html", ".htm",
        ".png", ".jpg", ".jpeg", ".webp", ".gif", ".bmp", ".mp3", ".mp4", ".apk", ".part", ".crdownload"
    )
    private val FILE_TAG = Regex("""\[(?:zip|7z|rar|gzip|bzip2|xz|zstd|empty|can't open|text/html|64DD BIOS|bytes(?: [0-9a-f]{2}){1,4}), (?:[0-9]{1,16} KB|[0-9]{1,16}\.[0-9] MB)] """)
    private val READ_TAG = Regex("""\[read: (IOException|FileNotFoundException|SecurityException|IllegalArgumentException|IllegalStateException|OutOfMemoryError|EOFException|ZipException|ErrnoException|AccessDeniedException|RemoteException|DeadObjectException|FileSystemException|unavailable)(?: (E[A-Z0-9]{2,14}))?] """)
    /** ZipUnreadable.kind's words, which hold no names. */
    private val ZIP_TAG = Regex("""\[zip: (?:encrypted|method(?: [0-9]{1,5})?|data descriptor|split|cut off|damaged)] """)
    private val TAG_RE = Regex("^\\[[^\\]]*\\] ")

    /** A raw filename can end in " x1234567". Only a stored group with a nameless
     * kind and a plausible bucket count can carry a multiplier across a retry. */
    internal fun kinds(l: List<String>, tags: Boolean = true, countLimit: Int? = null): JSONArray {
        val counts = sortedMapOf<String, Int>()
        for (s in l) {
            val c = if (countLimit == null) null else COUNT_RE.find(s)
            val base = if (c == null) s else s.substring(0, c.range.first)
            val k = kindOnly(base, tags)
            val n = if (c == null) 1 else {
                val bare = base.removePrefix(TAG_RE.find(base)?.value.orEmpty())
                val grouped = bare in FILE_KINDS || bare == "(none)" || bare == "(other)"
                c.groupValues[1].toInt().takeIf { grouped && it in 2..requireNotNull(countLimit) } ?: 1
            }
            counts[k] = (counts[k] ?: 0) + n
        }
        return JSONArray(counts.entries.take(MAX_NAMES).mapNotNull { (k, n) -> ReportJson.clean(if (n > 1) "$k x$n" else k, MAX_NAME) })
    }
    private val COUNT_RE = Regex(" x(\\d{1,7})$")

    /** A kept record's names made nameless (records kept by 0.2.10.x testers had file and folder names). */
    internal fun nameless(names: JSONObject, record: JSONObject? = null): JSONObject {
        fun list(k: String) = names.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()
        // Old records may lack totals. Preserve small grouped samples, never arbitrary numbers.
        fun limit(key: String) = record?.optInt(key, MAX_NAMES)?.coerceIn(0, 1_000_000) ?: MAX_NAMES
        return JSONObject().apply {
            put("other", kinds(list("other"), tags = false, countLimit = limit("otherFiles")))
            put("dirs", JSONArray())
            put("notRom", kinds(list("notRom"), countLimit = limit("notRoms") + (record?.optInt("bios", 0) ?: 0).coerceIn(0, MAX_NAMES)))
            put("failed", kinds(list("failed"), countLimit = limit("failed")))
        }
    }

    /** Keeps [record] for the next report unless it's the one last sent; nothing with Send reports off. */
    @Synchronized
    fun keep(ctx: Context, record: JSONObject) {
        if (!ReportPrefs.on(ctx)) return
        try {
            val key = record.toString()
            val sent = sentFile(ctx).takeIf { it.exists() }?.readText()
            if (key == sent) { file(ctx).delete(); return }
            ReportFiles.write(file(ctx), key)
        } catch (e: Exception) { JLog.w(TAG, "reports: can't keep the library record: $e") }
    }

    internal class Pending(val raw: String) {
        val record = JSONObject(raw)
    }

    @Synchronized
    internal fun waiting(ctx: Context): Pending? = file(ctx).takeIf { it.exists() }?.let {
        try { Pending(it.readText()) } catch (e: Exception) { it.delete(); null }
    }

    internal fun finish(ctx: Context, snapshot: Pending, code: Int) {
        try { finish(file(ctx), sentFile(ctx), snapshot, code) } catch (e: Exception) { JLog.w(TAG, "reports: $e") }
    }

    // A progress update may have been replaced by a failure while the POST was in flight.
    // Compare the stored bytes as text under the same lock as keep, without re-encoding JSON.
    @Synchronized
    internal fun finish(pending: File, sent: File, snapshot: Pending, code: Int) {
        if (code != 204 && code != 400 && code != 413) return
        if (!pending.isFile || pending.readText() != snapshot.raw) return
        if (code == 204) ReportFiles.write(sent, snapshot.raw)
        pending.delete()
    }
}
