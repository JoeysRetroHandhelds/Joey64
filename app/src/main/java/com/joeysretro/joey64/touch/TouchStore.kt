package com.joeysretro.joey64.touch

import android.content.Context
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.controls.ControlsStore
import org.json.JSONObject
import java.io.File

/**
 * Touch controls' settings: `files/controls/touch/all.json` and `games/<save name>.json` (a whole set with "own", the
 * rows the game changed: only those are the game's, every other row follows All games, as Controls' files; removed
 * again when it matches All games). In `controls/`, so backups and Game settings'
 * Controls part carry it.
 */
class TouchStore(private val dir: File) {
    constructor(context: Context) : this(File(File(context.filesDir, "controls"), "touch"))

    private val allFile = File(dir, "all.json")
    private val games = File(dir, "games")

    fun all(): TouchSettings = read(allFile)?.let { TouchSettings.fromJson(it) } ?: TouchSettings()

    /**
     * Player 1's macros went from [old] to [new] (code audit 4, D-M3: Macro buttons find theirs by name, so a rename or
     * delete left a button that did nothing). In every touch file, a Macro button whose macro that file's game no longer
     * has ([macrosFor]: the names it sees, null = All games) follows a rename, or goes when its macro was deleted.
     */
    fun macrosChanged(old: List<String>, new: List<String>, macrosFor: (String?) -> List<String>) {
        val renames = if (old.size == new.size) old.zip(new).filter { (a, b) -> a != b }.toMap() else emptyMap()
        val removed = (old.toSet() - new.toSet()) - renames.keys
        if (renames.isEmpty() && removed.isEmpty()) return
        for (save in listOf<String?>(null) + gamesWithOwn()) {
            val t = (if (save == null) read(allFile)?.let { TouchSettings.fromJson(it) } else game(save)) ?: continue
            val fixed = t.withMacros(renames, removed, macrosFor(save).toSet())
            if (fixed != t) { save(save, fixed); JLog.i(TAG, "touch controls: macro buttons follow a macro change (${save ?: "All games"})") }
        }
    }
    fun saveAll(t: TouchSettings) = write(allFile, t.toJson())

    /** A game's touch controls: All games' with the game's own rows; a file from before "own" is the game's whole. */
    fun game(saveName: String): TouchSettings? = read(gameFile(saveName))?.let { o ->
        val t = TouchSettings.fromJson(o)
        val own = o.optJSONArray("own") ?: return@let t
        (0 until own.length()).map { own.optString(it) }.fold(all()) { s, r -> s.rowFrom(r, t) }
    }
    /** The rows [saveName] has of its own: they stay the game's where All games has the same value now. */
    fun ownRows(saveName: String): Set<String> = read(gameFile(saveName))?.let { o ->
        o.optJSONArray("own")?.let { a -> (0 until a.length()).map { a.optString(it) }.toSet() } ?: TouchSettings.fromJson(o).changedFrom(all())
    } ?: emptySet()
    fun forGame(saveName: String?): TouchSettings = saveName?.let { game(it) } ?: all()

    /**
     * A game's settings: the rows that differ from All games' and the ones the game had that [t] leaves as they were,
     * without [drop] (rows put back on All games'); none, and the file goes. [from]: the game [t] comes from (a copy).
     */
    fun saveGame(saveName: String, t: TouchSettings, drop: Set<String> = emptySet(), from: String = saveName) {
        val kept = game(from)?.let { ownRows(from) - t.changedFrom(it) - drop }.orEmpty()
        val own = t.changedFrom(all()) + kept
        if (own.isEmpty()) removeGame(saveName) else write(gameFile(saveName), t.toJson().put("own", org.json.JSONArray(own.sorted())))
    }
    fun removeGame(saveName: String) { val f = gameFile(saveName); if (!f.delete() && f.exists()) JLog.e(TAG, "can't remove $saveName's touch controls") }

    fun gamesWithOwn(): List<String> = games.listFiles { f -> f.isFile && f.name.endsWith(".json") }
        ?.map { it.name.removeSuffix(".json") }?.sorted() ?: emptyList()

    fun changeCount(saveName: String): Int = ownRows(saveName).size

    /** Save for [saveName] (null: All games). */
    fun save(saveName: String?, t: TouchSettings, drop: Set<String> = emptySet()) = if (saveName == null) saveAll(t) else saveGame(saveName, t, drop)

    private fun gameFile(saveName: String) = File(games, ControlsStore.safe(saveName) + ".json")

    private fun read(f: File): JSONObject? {
        if (!f.isFile) return null
        return try { JSONObject(f.readText()) } catch (e: Exception) { JLog.e(TAG, "can't read ${f.name}: ${e.javaClass.simpleName}"); null }
    }

    private fun write(f: File, o: JSONObject) {
        try {
            f.parentFile?.mkdirs()
            val part = File(f.parentFile, f.name + ".part")
            part.writeText(o.toString(1))
            if (!part.renameTo(f)) { f.delete(); if (!part.renameTo(f)) throw java.io.IOException("can't rename ${part.name}") }
        } catch (e: Exception) {
            JLog.e(TAG, "can't write ${f.name}: $e")
        }
    }

    companion object { private const val TAG = "Joey64Touch" }
}
