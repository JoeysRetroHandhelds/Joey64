package com.joeysretro.joey64

import android.app.ActivityManager
import android.content.Context
import android.system.ErrnoException
import android.system.Os

/**
 * Whether another process of this app is there. Never by /proc/<pid>: Android hides a release build's other processes
 * there (hidepid, and only a debuggable app's processes are dumpable), so such a check works in every debug build and
 * always says gone to a player. OwnProcessTest keeps it out of the sources.
 */
object OwnProcess {
    /** [pid] is a process of this app now. Signal 0 only asks; a number another app has by now is refused. */
    fun alive(pid: Int): Boolean = pid > 0 && try { Os.kill(pid, 0); true } catch (_: ErrnoException) { false }

    /** The name Android has for this app's process [pid], null when it has none. */
    private fun name(ctx: Context, pid: Int): String? =
        try { ctx.getSystemService(ActivityManager::class.java).runningAppProcesses } catch (_: Exception) { null }
            ?.firstOrNull { it.pid == pid }?.processName

    /**
     * [pid] is this app's process [suffix] (":warm"; "" for the one the game and the library run in). A number is used
     * again after its process ends, so a kept one can be another process of ours by now, this one too. One that can't be
     * named counts when it is [alive].
     */
    fun named(ctx: Context, pid: Int, suffix: String): Boolean =
        alive(pid) && name(ctx, pid).let { it == null || it == ctx.packageName + suffix }

    /** Ends this app's process [suffix] with the number [pid], only when Android says it is that one. */
    fun kill(ctx: Context, pid: Int, suffix: String): Boolean {
        if (pid == android.os.Process.myPid() || name(ctx, pid) != ctx.packageName + suffix) return false
        android.os.Process.killProcess(pid)
        return true
    }
}
