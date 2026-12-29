package com.joeysretro.joey64.video

import android.content.Context
import com.joeysretro.joey64.JLog
import org.json.JSONObject
import java.io.File

/** 0.3.0 could save an inflated peak. Reset HDR alone, including for games started outside the library.
 * The marker is outside backups. Each settings file also carries its own HDR version so a later
 * partial restore or a single old file cannot silently re-enable HDR. */
internal object HdrUpgrade {
    const val VERSION_KEY = "hdrVersion"
    const val VERSION = 2
    fun current(o: JSONObject) = o.optInt(VERSION_KEY) >= VERSION

    fun start(context: Context) = start(File(context.filesDir, "video"), File(context.noBackupFilesDir, "hdr-v2.done"))

    @Synchronized fun start(dir: File, done: File) {
        if (done.exists() || !dir.isDirectory) return
        if (restored(dir)) try {
            done.createNewFile()
        } catch (e: Exception) {
            JLog.w("Joey64Video", "HDR upgrade marker: $e")
        }
    }

    @Synchronized fun restored(dir: File): Boolean = try {
        val calibration = File(dir, "hdr.json")
        if (calibration.isFile && !current(JSONObject(calibration.readText()))) {
            check(calibration.delete()) { "cannot remove old HDR calibration" }
        }
        reset(File(dir, "all.json"))
        val games = File(dir, "games")
        if (games.isDirectory) {
            for (f in checkNotNull(games.listFiles())) if (f.extension == "json") reset(f)
        }
        true
    } catch (e: Exception) {
        // Reads also ignore legacy HDR. Leave the marker absent and retry on the next start.
        JLog.w("Joey64Video", "HDR upgrade: $e")
        false
    }

    private fun reset(file: File) {
        if (!file.isFile) return
        val o = JSONObject(file.readText())
        if (current(o) || !o.has(VideoKey.Hdr.key)) return
        o.remove(VideoKey.Hdr.key)
        // Keep unknown keys and their original types. No per-game settings remain for an HDR-only file.
        if (o.keys().asSequence().all { it == "version" }) {
            check(file.delete()) { "cannot remove empty ${file.name}" }
            return
        }
        val part = File(file.parentFile, file.name + ".hdr-part")
        try {
            part.writeText(o.toString(1))
            check(part.renameTo(file)) { "cannot replace ${file.name}" }
        } finally {
            part.delete()
        }
    }
}
