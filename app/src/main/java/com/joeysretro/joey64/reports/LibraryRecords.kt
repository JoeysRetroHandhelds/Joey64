package com.joeysretro.joey64.reports

import android.content.Context
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.library.LibraryScanner
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The library scan for reports (Joey 2026-11-30, "yes add it", after a player's Ocarina of Time never showed in the
 * library and no report could say why: a report only had played games). The scan's counts and the names of what it left
 * out: files that aren't ROM names (a .rar, a .gz), files read that aren't N64 ROMs, files that couldn't be read, and the
 * picked folder's subfolders not scanned. File names only, no paths. One record, replaced by each scan and kept only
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
            put("names", JSONObject().apply {
                put("other", names(otherFiles)); put("dirs", names(otherDirs)); put("notRom", names(notRoms)); put("failed", names(failed))
            })
        }

    internal fun names(l: List<String>) = JSONArray(l.distinct().sorted().take(MAX_NAMES).mapNotNull { ReportJson.clean(it, MAX_NAME) })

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
