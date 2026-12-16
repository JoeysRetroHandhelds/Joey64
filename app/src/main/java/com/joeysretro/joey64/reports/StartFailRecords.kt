package com.joeysretro.joey64.reports

import android.content.Context
import com.joeysretro.joey64.JLog
import org.json.JSONObject
import java.io.File

/**
 * Games the library started that didn't start (2026-11-30, after a player said 3 of 80 games worked on their
 * Retroid Pocket 5 and no report could show it: a session only begins once the core has loaded the game). The game's ID,
 * why it didn't start ([com.joeysretro.joey64.launcher.GameStartFailed.Why]), the file's format and the process, whose log
 * excerpt [ReportSender] adds when it sends. No file names. Waits in files/reports/startfails/<time>-<pid>.json and rides
 * with the day's first report, like an import; Send reports Off keeps nothing. Server: migrations/0011-start-failures.sql.
 */
object StartFailRecords {
    private const val TAG = "Joey64Reports"
    /** Kept at most: a folder of hacks that all fail sends the newest. */
    const val MAX_KEPT = 20

    fun dir(ctx: Context) = File(ReportFiles.dir(ctx), "startfails")

    /** The ROM file's format from its name, as the server takes it, or null. */
    fun format(fileName: String?): String? =
        fileName?.substringAfterLast('.', "")?.lowercase()?.takeIf { it in FORMATS }

    val FORMATS = listOf("z64", "v64", "n64", "zip", "7z", "ndd", "d64")

    /** [until]: the log time its excerpt ends at, "MM-dd HH:mm:ss" ([logTime]); never sent itself. */
    fun record(md5: String, why: String, format: String?, until: String? = null): JSONObject = JSONObject().apply {
        put("type", "startfail"); put("md5", md5); put("why", why)
        format?.let { put("format", it) }
        until?.let { put("until", it) }
    }

    /** A time as the session log's lines start ("11-30 19:35:01"), [afterMs] from now (the last lines are still being written). */
    fun logTime(afterMs: Long = 3000): String =
        java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date(System.currentTimeMillis() + afterMs))

    /** Keeps a failed start for the next report; nothing with Send reports off or without a game ID. */
    fun keep(ctx: Context, md5: String?, why: String, fileName: String?) {
        val m = ReportJson.md5(md5) ?: return
        if (!ReportPrefs.on(ctx)) return
        try {
            val d = dir(ctx)
            ReportFiles.write(File(d, "${System.currentTimeMillis()}-${android.os.Process.myPid()}.json"), record(m, why, format(fileName), logTime()).put("logName", com.joeysretro.joey64.LogFiles.session).toString())
            d.listFiles { f -> f.name.endsWith(".json") }.orEmpty().sortedByDescending { it.name }.drop(MAX_KEPT).forEach { it.delete() }
        } catch (e: Exception) { JLog.w(TAG, "reports: can't keep the failed start: $e") }
    }

    /** The records waiting, oldest first; one that doesn't read is deleted. */
    fun waiting(ctx: Context): List<Pair<File, JSONObject>> =
        dir(ctx).listFiles { f -> f.name.endsWith(".json") }.orEmpty().sortedBy { it.name }
            .mapNotNull { f -> try { f to JSONObject(f.readText()) } catch (e: Exception) { f.delete(); null } }

    /** The process a record's file names ("<time>-<pid>.json"). */
    fun pidOf(f: File): Int? = f.nameWithoutExtension.substringAfter('-').toIntOrNull()
}
