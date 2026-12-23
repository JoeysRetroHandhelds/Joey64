package com.joeysretro.joey64.reports

import android.content.Context
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.library.FolderLook
import org.json.JSONObject
import java.io.File

/**
 * Each M64Plus FZ or RetroArch import, kept for the next report while Send reports is on (2026-11-30: "No report field
 * records FZ imports - why not?", then "just do it"; server migrations/0009-imports.sql). Counts only: where from, the
 * layout, the games and files found, what became of them and what the picked folder looked like ([FolderLook]: fixed words
 * and numbers). No file or folder names. Waits in files/reports/imports/
 * <time>.json and rides with the day's first report, like crashes; Send reports Off deletes them with the rest.
 */
object ImportRecords {
    private const val TAG = "Joey64Reports"

    fun dir(ctx: Context) = File(ReportFiles.dir(ctx), "imports")

    /** An import's counts, by [ReportJson.IMPORT_COUNTS]' names. */
    data class Counts(
        val games: Int, val inLibrary: Int, val savesFound: Int, val statesFound: Int,
        val savesCopied: Int = 0, val statesCopied: Int = 0, val already: Int = 0, val replaced: Int = 0, val kept: Int = 0,
        val failed: Int = 0, val unmatched: Int = 0,
        /** Why the failed ones failed, counted ([reasons]): "state: state not readable x2". No names. */
        val failedWhy: List<String> = emptyList(),
    )

    /** [why] (one line a failed file) counted: each reason once with "xN" when more than one, at most 8 of them. */
    fun reasons(why: List<String>): List<String> =
        why.groupingBy { it }.eachCount().entries.take(8).map { (r, n) -> if (n > 1) "$r x$n" else r }

    /** The record as kept and sent ([ReportJson.importEvent] checks it again when it goes). */
    fun record(source: String, layout: String?, c: Counts, look: FolderLook? = null): JSONObject = JSONObject().apply {
        put("type", "import")
        put("source", source)
        layout?.let { put("layout", it) }
        put("games", c.games); put("inLibrary", c.inLibrary); put("savesFound", c.savesFound); put("statesFound", c.statesFound)
        put("savesCopied", c.savesCopied); put("statesCopied", c.statesCopied); put("already", c.already); put("replaced", c.replaced)
        put("kept", c.kept); put("failed", c.failed); put("unmatched", c.unmatched)
        // Server 0012 keeps it (failed_why); before that the server leaves it out (it reads the import's known fields only).
        if (c.failedWhy.isNotEmpty()) put("failedWhy", org.json.JSONArray(c.failedWhy.map { it.take(60) }))
        // Server 0019 keeps these; before that the server leaves them out.
        if (look != null) {
            put("picked", look.picked.id)
            for ((name, depth) in look.seen) put(name.key, depth)
            put("unusable", look.unusable)
            put("readFailed", look.readFailed)
        }
    }

    /** Keeps [record] for the next report; nothing with Send reports off. */
    fun keep(ctx: Context, record: JSONObject) {
        if (!ReportPrefs.on(ctx)) return
        try { ReportFiles.write(File(dir(ctx), "${System.currentTimeMillis()}.json"), record.toString()) }
        catch (e: Exception) { JLog.w(TAG, "reports: can't keep the import record: $e") }
    }

    /** The records waiting, oldest first; one that doesn't read is deleted. */
    fun waiting(ctx: Context): List<Pair<File, JSONObject>> =
        dir(ctx).listFiles { f -> f.name.endsWith(".json") }.orEmpty().sortedBy { it.name }
            .mapNotNull { f -> try { f to JSONObject(f.readText()) } catch (e: Exception) { f.delete(); null } }

    /**
     * FZ's layout from where its saves and slot states were: [loose] files in GameData itself (Use flat game data folder
     * structure), [inFolders] in the games' own folders. Null when there were none (AutoSaves stays in the game's folder
     * either way, so it says nothing).
     */
    fun fzLayout(loose: Int, inFolders: Int): String? = when {
        loose == 0 && inFolders == 0 -> null
        loose == 0 -> "pergame"
        inFolders == 0 -> "flat"
        else -> "mixed"
    }

    /**
     * RetroArch's layout from its files' [paths] (from the picked folder): "folders" when they are in folders inside saves/
     * and states/ (RetroArch's Sort saves/states by core), "flat" when loose there, "mixed" for both, null for none.
     */
    fun raLayout(paths: List<List<String>>): String? {
        if (paths.isEmpty()) return null
        fun inFolder(p: List<String>): Boolean {
            val at = p.indexOfLast { it.equals("saves", ignoreCase = true) || it.equals("states", ignoreCase = true) }
            return p.size - at - 1 > 1
        }
        val (folders, loose) = paths.partition(::inFolder)
        return when { loose.isEmpty() -> "folders"; folders.isEmpty() -> "flat"; else -> "mixed" }
    }

    private val RA_SUFFIX = Regex("""\.(srm|state\d*|state\.auto)$""", RegexOption.IGNORE_CASE)

    /** The game a RetroArch save or state file is for: its name without `.srm` / `.state1` / `.state.auto`. */
    fun raGame(fileName: String): String = fileName.replace(RA_SUFFIX, "")
}
