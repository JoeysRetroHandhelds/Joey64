package com.joeysretro.joey64.video

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File

/**
 * What the `lz4` file in a pack's conv/ folder says about its LZ4 pass (TexConvertService.repack):
 *  - "trying <n> <pid>": try n runs, or ran, in process pid
 *  - "again <n>": n tries were cut short; another one is due
 *  - "lz4 <entries>": done
 *  - "kept: <why>": not tried again, the pack plays from the file it had
 *
 * A pass is cut short by more than a crash: Joey64 force-stopped, the device switched off, an app update, Android taking
 * the memory. A 2.3 GB pack takes minutes, so those are tried again, [TRIES] times in all. A crash in the core isn't.
 */
object TexRepack {
    const val TRIES = 3
    const val CRASHED = "kept: the core crashed"
    const val CUT_SHORT = "kept: cut short $TRIES times"
    /** Written before the tries were counted, for any pass that didn't come back. It gets the tries that are left. */
    private const val OLD_CRASHED = "kept: crashed"

    /** The pass is over or running: none is due. */
    fun settled(marker: String?) = marker != null && marker != OLD_CRASHED && !marker.startsWith("again ")

    /** The tries already cut short, for the next one's number. */
    fun cutShort(marker: String?): Int = when {
        marker == null -> 0
        marker == OLD_CRASHED -> 1
        else -> marker.removePrefix("again ").toIntOrNull() ?: 0
    }

    fun trying(before: String?, pid: Int) = "trying ${cutShort(before) + 1} $pid"

    /** The try [marker] names stopped without an end: what to write now. */
    fun ended(marker: String, crashed: Boolean): String {
        val n = number(marker)
        return if (crashed) CRASHED else if (n >= TRIES) CUT_SHORT else "again $n"
    }

    /**
     * What a pass that never came back leaves, or null with nothing to change (no try open, or it still runs).
     * "trying" alone was written before the tries were counted.
     */
    fun after(marker: String?, running: (Int) -> Boolean, crashed: (Int) -> Boolean): String? {
        if (marker == null || (marker != "trying" && !marker.startsWith("trying "))) return null
        val pid = marker.split(' ').getOrNull(2)?.toIntOrNull()
        if (pid != null && running(pid)) return null
        return ended(marker, pid != null && crashed(pid))
    }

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
