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

    /** [pid] is this app's process whose name ends in [suffix]; one that can't be named counts when it is [alive]. */
    fun named(ctx: Context, pid: Int, suffix: String): Boolean {
        if (!alive(pid)) return false
        val all = try { ctx.getSystemService(ActivityManager::class.java).runningAppProcesses } catch (_: Exception) { null }
        return all?.firstOrNull { it.pid == pid }?.processName?.endsWith(suffix) ?: true
    }
}
