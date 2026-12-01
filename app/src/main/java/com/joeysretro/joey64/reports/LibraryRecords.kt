package com.joeysretro.joey64.reports

import android.content.Context
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.library.LibraryScanner
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The library scan for reports (Joey 2026-11-30, "yes add it", after a player's Ocarina of Time never showed in the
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

    fun record(r: LibraryScanner.Result, otherFiles: List<String>, otherDirs: List<String>, notRoms: List<String>, failed: List<String>): JSONObject =
        JSONObject().apply {
            put("type", "library")
            put("folders", r.folders); put("foldersSkipped", r.foldersSkipped); put("files", r.files); put("games", r.games)
            put("notRoms", notRoms.size); put("failed", failed.size); put("otherFiles", otherFiles.size)
            put("names", nameless(otherFiles, notRoms, failed))
        }

    /**
     * What's left out, without names (Joey 2026-12-01, "Stop sending names", release audit: the names weren't on What's
     * sent): each file as its kind only, ".rar" or "[zip, 25.3 MB] .z64", counted ("x3"); subfolders not at all.
     */
    internal fun nameless(otherFiles: List<String>, notRoms: List<String>, failed: List<String>) = JSONObject().apply {
        put("other", kinds(otherFiles)); put("dirs", JSONArray()); put("notRom", kinds(notRoms)); put("failed", kinds(failed))
    }

    /** "Zelda.rar" -> ".rar"; "[zip, 25.3 MB] Ocarina.z64" -> "[zip, 25.3 MB] .z64"; no extension -> "(none)". */
    internal fun kindOnly(s: String): String {
        val tag = TAG_RE.find(s)
        val name = if (tag != null) s.substring(tag.value.length) else s
        val dot = name.lastIndexOf('.')
        val ext = if (dot >= 0 && name.length - dot in 2..9 && name.substring(dot + 1).all { it.isLetterOrDigit() })
            name.substring(dot).lowercase() else "(none)"
        return (tag?.value ?: "") + ext
    }
    private val TAG_RE = Regex("^\\[[^\\]]*\\] ")

    /** Counted kinds; an entry already counted (" x3", a kept record sent again) keeps its count. */
    internal fun kinds(l: List<String>): JSONArray {
        val counts = sortedMapOf<String, Int>()
        for (s in l) {
            val c = COUNT_RE.find(s)
            val k = kindOnly(if (c != null) s.substring(0, c.range.first) else s)
            counts[k] = (counts[k] ?: 0) + (c?.groupValues?.get(1)?.toIntOrNull() ?: 1)
        }
        return JSONArray(counts.entries.take(MAX_NAMES).mapNotNull { (k, n) -> ReportJson.clean(if (n > 1) "$k x$n" else k, MAX_NAME) })
    }
    private val COUNT_RE = Regex(" x(\\d{1,7})$")

    /** A kept record's names made nameless (records kept by 0.2.10.x testers had file and folder names). */
    internal fun nameless(names: JSONObject): JSONObject {
        fun list(k: String) = names.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()
        return nameless(list("other"), list("notRom"), list("failed"))
    }

    /** Keeps [record] for the next report unless it's the one last sent; nothing with Send reports off. */
    fun keep(ctx: Context, record: JSONObject) {
        if (!ReportPrefs.on(ctx)) return
        try {
            val key = record.toString()
            val sent = sentFile(ctx).takeIf { it.exists() }?.readText()
            if (key == sent) { file(ctx).delete(); return }
            ReportFiles.write(file(ctx), key)
        } catch (e: Exception) { JLog.w(TAG, "reports: can't keep the library record: $e") }
    }

    /** The record waiting, or null. */
    fun waiting(ctx: Context): JSONObject? = file(ctx).takeIf { it.exists() }?.let {
        try { JSONObject(it.readText()) } catch (e: Exception) { it.delete(); null }
    }

    /** The server took [record]: the next scan keeps one only if something changed. */
    fun sent(ctx: Context, record: JSONObject) {
        try { ReportFiles.write(sentFile(ctx), record.toString()); file(ctx).delete() } catch (e: Exception) { JLog.w(TAG, "reports: $e") }
    }
}
