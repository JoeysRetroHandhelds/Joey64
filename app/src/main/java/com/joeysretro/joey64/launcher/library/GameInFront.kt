package com.joeysretro.joey64.launcher.library

import android.os.SystemClock

/**
 * Whether a game screen of this process is in front, so a library scan left running behind it waits (daily reports
 * 2026-12-11: a Retroid Pocket Duo's scan ran for 25 minutes beside a Mario Kart 64 session that drew 0.2 fps), and how
 * long games have been in front, which the scan's read time leaves out.
 */
object GameInFront {
    @Volatile private var since = 0L
    @Volatile private var total = 0L

    @Synchronized fun set(inFront: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (inFront && since == 0L) since = now
        if (!inFront && since != 0L) { total += now - since; since = 0L }
    }

    val playing: Boolean get() = since != 0L

    /** Milliseconds a game has been in front since the process started (uptime: not while asleep). */
    fun millis(): Long { val s = since; return total + if (s != 0L) SystemClock.uptimeMillis() - s else 0L }

    /** Waits while a game is in front, as long as [stillWanted] says. */
    fun waitWhilePlaying(stillWanted: () -> Boolean) {
        while (playing && stillWanted()) Thread.sleep(500)
    }
}
