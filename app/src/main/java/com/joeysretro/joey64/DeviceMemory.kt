package com.joeysretro.joey64

import android.app.ActivityManager
import android.content.Context

object DeviceMemory {
    /** The device's memory in MB as Android reports it: a little under what the box says (6 GB reads as 5.3 to 5.7). */
    fun totalMb(ctx: Context): Long {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.totalMem shr 20
    }
}
