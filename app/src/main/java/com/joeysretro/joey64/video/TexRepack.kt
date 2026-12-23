package com.joeysretro.joey64.video

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File

/**
 * What the `lz4` file in a pack's conv/ folder says about its LZ4 pass (TexConvertService.repack):
 *  - "trying <n> <pid> <bytes>": a try runs, or ran, in process pid, from a part-written copy good for that many bytes
 *    (its last save point, 0: from the start); n counts it and the tries before it that got no further
 *  - "again <n>": it was cut short, and n tries in a row got no further; another one is due
 *  - "lz4 <entries>": done
 *  - "kept: <why>": not tried again, the pack plays from the file it had
 *
 * A pass is cut short by more than a crash: Joey64 force-stopped, the device switched off, an app update, Android taking
 * the memory. A 2.3 GB pack takes minutes, so the next try goes on from the last save point, until [TRIES] tries in a row
 * reach no new one. A crash in the core isn't tried again.
 */
object TexRepack {
    const val TRIES = 3
    const val CRASHED = "kept: the core crashed"
    const val CUT_SHORT = "kept: cut short $TRIES times without getting further"
    /** Written before the tries were counted, for any pass that didn't come back. It counts as one try. */
    private const val OLD_CRASHED = "kept: crashed"

    /** The pass is over or running: none is due. */
    fun settled(marker: String?) = marker != null && marker != OLD_CRASHED && !marker.startsWith("again ")

    /** The tries in a row that got no further, for the next one's number. */
    fun cutShort(marker: String?): Int = when {
        marker == null -> 0
        marker == OLD_CRASHED -> 1
        else -> marker.removePrefix("again ").toIntOrNull() ?: 0
    }

    /** [from]: the bytes the part-written copy is good for ([savedBytes]). */
    fun trying(before: String?, pid: Int, from: Long) = "trying ${cutShort(before) + 1} $pid $from"

    /** The try [marker] names stopped without an end, its copy good for [saved] bytes: what to write now. */
    fun ended(marker: String, crashed: Boolean, saved: Long): String {
        val n = number(marker)
        return when {
            crashed -> CRASHED
            saved > (marker.split(' ').getOrNull(3)?.toLongOrNull() ?: 0L) -> "again 0"
            n >= TRIES -> CUT_SHORT
            else -> "again $n"
        }
    }

    /**
     * What a pass that never came back leaves, or null with nothing to change (no try open, or it still runs).
     * "trying" alone was written before the tries were counted.
     */
    fun after(marker: String?, running: (Int) -> Boolean, crashed: (Int) -> Boolean, saved: () -> Long): String? {
        if (marker == null || (marker != "trying" && !marker.startsWith("trying "))) return null
        val pid = marker.split(' ').getOrNull(2)?.toIntOrNull()
        if (pid != null && running(pid)) return null
        return ended(marker, pid != null && crashed(pid), saved())
    }

    /** The part-written copy of [hts] and the core's progress note beside it. */
    fun copyOf(hts: File) = File(hts.parentFile, hts.name.removeSuffix(TexPacks.SUFFIX) + COPY)
    fun noteOf(hts: File) = File(hts.parentFile, hts.name.removeSuffix(TexPacks.SUFFIX) + NOTE)
    /** A file of an unfinished pass, whatever the pack's file was called then. */
    fun isPart(f: File) = f.name.endsWith(COPY) || f.name.endsWith(NOTE) || f.name.endsWith("$NOTE.part")
    private const val COPY = ".lz4tmp"
    private const val NOTE = ".lz4note"

    /**
     * How far the copy is good, from the core's note (texpack_repack.cpp: "J64R", then the 8th word); 0 without one. Only
     * for counting tries: the core checks the note and the copy itself before it goes on from them.
     */
    fun savedBytes(note: File): Long = try { savedBytes(note.readText()) } catch (e: Exception) { 0L }
    fun savedBytes(note: String): Long = note.split(' ').let { w -> if (w.size == 10 && w[0] == "J64R") w[7].toLongOrNull()?.coerceAtLeast(0L) else null } ?: 0L

    /** The room a pass needs beside the pack ([size]) when an unfinished copy already takes up [held] bytes. */
    fun room(size: Long, held: Long): Long = (size - held).coerceAtLeast(1L)

    private fun number(marker: String) = marker.split(' ').getOrNull(1)?.toIntOrNull() ?: 1

    /** [pid] is a converter process now (an app sees its own processes in /proc; a number used again by another isn't one). */
    fun converterRuns(pid: Int): Boolean =
        try { File("/proc/$pid/cmdline").readText().trimEnd('\u0000').endsWith(PROCESS) } catch (e: Exception) { false }

    /** Android's record says the converter process [pid] ended in a crash (Android 11+; false when it can't say). */
    fun converterCrashed(context: Context, pid: Int): Boolean {
        if (Build.VERSION.SDK_INT < 30) return false
        return try {
            context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, pid, 0)
                .firstOrNull { it.processName.endsWith(PROCESS) }
                ?.let { it.reason == ApplicationExitInfo.REASON_CRASH || it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE } == true
        } catch (e: Exception) { false }
    }

    private const val PROCESS = ":texconv"
}
